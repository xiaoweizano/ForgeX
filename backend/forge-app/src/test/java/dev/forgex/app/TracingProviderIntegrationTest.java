package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageLifecycleService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * V3.4 adoption-driven distributed-tracing providers (ADR-048): the {@code distributed-tracing}
 * capability contributes trace-context propagation plus an OTLP/HTTP JSON exporter to the Node,
 * Python and Go families through their existing source slots; nothing is generated unless selected.
 */
@SpringBootTest
class TracingProviderIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    PackageImportService importService;

    @Autowired
    PackageLifecycleService lifecycleService;

    @Autowired
    Resolver resolver;

    @Autowired
    Generator generator;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:sqlite:"
                        + TEST_ROOT
                                .resolve("data/forgex.db")
                                .toAbsolutePath()
                                .toString()
                                .replace('\\', '/')
                        + "?busy_timeout=5000&foreign_keys=true");
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void nodeServiceGetsTracingModuleOnlyWhenSelected() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/node-ts-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/tracing-node");

        ObjectNode plain = (ObjectNode) loadSpec("node-ts-service.yaml");
        var plainOutcome = resolver.resolve(ProjectSpec.parse(plain), false);
        assertThat(plainOutcome.status())
                .as("diagnostics: %s", plainOutcome.diagnostics())
                .isEqualTo("valid");
        assertThat(generator.generate(plainOutcome.plan()).files().keySet())
                .noneMatch(path -> path.startsWith("src/tracing/"));

        ObjectNode spec = (ObjectNode) loadSpec("node-ts-service-tracing.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet()).contains("src/tracing/tracing.ts", "src/tracing/tracing.test.ts");
        assertThat(text(files.get("src/tracing/tracing.ts")))
                .contains("export function parseTraceparent")
                .contains("export function formatTraceparent")
                .contains("export class Tracer")
                .contains("otlpPayload(spans: Span[])")
                .contains("export class OtlpHttpExporter")
                .contains("'/v1/traces'");
        assertThat(text(files.get("src/tracing/tracing.test.ts")))
                .contains("import test from 'node:test'")
                .contains("parses and formats W3C traceparent headers")
                .contains("exports spans as OTLP/HTTP JSON batches");
        assertThat(text(files.get("README.md")))
                .contains("## Distributed tracing")
                .contains("OtlpHttpExporter");

        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
        writeZip("generated-node-tracing-smoke.zip", generated.zip());
    }

    @Test
    void nodeEventBlueprintGetsWorkspaceTracingModule() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/node-ts-event-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/tracing-node");

        ObjectNode spec = (ObjectNode) loadSpec("node-ts-event-service.yaml");
        addTracingCapability(spec, "org.forgex.tracing.node");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");

        assertThat(generator.generate(outcome.plan()).files().keySet())
                .contains("packages/service/src/tracing/tracing.ts", "packages/service/src/tracing/tracing.test.ts")
                .doesNotContain("src/tracing/tracing.ts");
    }

    @Test
    void pythonServiceGetsTracingPackageAndPytestSuite() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/python-pytest-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/tracing-python");

        ObjectNode spec = (ObjectNode) loadSpec("python-pytest-service-tracing.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains("src/tracing/__init__.py", "src/tracing/tracing.py", "tests/tracing/test_tracing.py");
        assertThat(text(files.get("src/tracing/__init__.py")))
                .contains("from .tracing import OtlpHttpExporter, Span, SpanContext, Tracer");
        assertThat(text(files.get("src/tracing/tracing.py")))
                .contains("def parse_traceparent(")
                .contains("def format_traceparent(")
                .contains("class Tracer:")
                .contains("def otlp_payload(")
                .contains("class OtlpHttpExporter:")
                .contains("'/v1/traces'");
        assertThat(text(files.get("tests/tracing/test_tracing.py")))
                .contains("from tracing import OtlpHttpExporter, Tracer, format_traceparent, parse_traceparent")
                .contains("def test_exports_spans_as_otlp_http_json_batches()");
        assertThat(text(files.get("README.md")))
                .contains("## Distributed tracing")
                .contains("OtlpHttpExporter");

        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
        writeZip("generated-python-tracing-smoke.zip", generated.zip());
    }

    @Test
    void goServiceGetsTracingPackageAndGoTest() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/go-http-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/tracing-go");

        ObjectNode spec = (ObjectNode) loadSpec("go-http-service-tracing.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet()).contains("cmd/service/tracing/tracing.go", "cmd/service/tracing/tracing_test.go");
        assertThat(text(files.get("cmd/service/tracing/tracing.go")))
                .contains("package tracing")
                .contains("func ParseTraceparent(header string) (SpanContext, bool)")
                .contains("func FormatTraceparent(spanContext SpanContext) string")
                .contains("type Tracer struct")
                .contains("func (t *Tracer) OtlpPayload(spans []Span) map[string]any")
                .contains("type OtlpHTTPExporter struct")
                .contains("\"/v1/traces\"");
        assertThat(text(files.get("cmd/service/tracing/tracing_test.go")))
                .contains("package tracing")
                .contains("func TestTraceparentRoundTrip(t *testing.T)")
                .contains("func TestExportPostsOtlpJson(t *testing.T)");
        assertThat(text(files.get("README.md")))
                .contains("## Distributed tracing")
                .contains("OtlpHTTPExporter");

        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
        writeZip("generated-go-tracing-smoke.zip", generated.zip());
    }

    private static void addTracingCapability(ObjectNode spec, String providerId) {
        ArrayNode capabilities = spec.putArray("capabilities");
        ObjectNode selection = capabilities.addObject();
        selection.put("capability", "distributed-tracing");
        selection.put("selection", "primary");
        selection.putObject("provider").put("id", providerId).put("versionRange", "1.0.0");
    }

    private void writeZip(String fileName, byte[] zip) throws IOException {
        Path zipOut = Paths.get("target", fileName).toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, zip);
    }

    private JsonNode loadSpec(String fixture) throws IOException {
        return objectMapper.readTree(objectMapper.writeValueAsString(
                new org.yaml.snakeyaml.Yaml().load(Files.readString(repo("examples/projects/" + fixture)))));
    }

    private void importAndEnable(PackageType type, String directory) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        Path root = repo(directory);
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(file -> {
                try {
                    files.put(root.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        byte[] archive = DeterministicZip.build(files);
        var result = importService.importPackage(
                new ImportCommand(type, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false));
        assertThat(result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
        lifecycleService.enable(
                type, result.record().packageId(), result.record().version(), "test", null);
    }

    private static Path repo(String relative) {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, relative).toAbsolutePath().normalize();
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-tracing-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

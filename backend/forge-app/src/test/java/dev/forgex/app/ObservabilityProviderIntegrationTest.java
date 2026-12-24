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
 * V3.3 opt-in observability providers (ADR-047): the {@code metrics} capability contributes a
 * health/metrics module plus its test suite to the Node, Python and Go families through their
 * existing source slots; nothing is generated unless the capability is selected.
 */
@SpringBootTest
class ObservabilityProviderIntegrationTest {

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
    void nodeServiceGetsObservabilityModuleOnlyWhenSelected() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/node-ts-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/observability-node");

        // Opt-in: without the metrics capability selection no observability files are generated.
        ObjectNode plain = (ObjectNode) loadSpec("node-ts-service.yaml");
        var plainOutcome = resolver.resolve(ProjectSpec.parse(plain), false);
        assertThat(plainOutcome.status())
                .as("diagnostics: %s", plainOutcome.diagnostics())
                .isEqualTo("valid");
        assertThat(generator.generate(plainOutcome.plan()).files().keySet())
                .noneMatch(path -> path.startsWith("src/observability/"));

        ObjectNode spec = (ObjectNode) loadSpec("node-ts-service-observability.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains("src/observability/observability.ts", "src/observability/observability.test.ts");
        assertThat(text(files.get("src/observability/observability.ts")))
                .contains("export interface HealthReport")
                .contains("export class ObservabilityRegistry")
                .contains("increment(name: string, delta = 1): void")
                .contains("renderPrometheus(): string");
        assertThat(text(files.get("src/observability/observability.test.ts")))
                .contains("import test from 'node:test'")
                .contains("reports health and renders counters and gauges in Prometheus text format");
        assertThat(text(files.get("README.md")))
                .contains("## Observability (health and metrics)")
                .contains("ObservabilityRegistry");

        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
        writeZip("generated-node-observability-smoke.zip", generated.zip());
    }

    @Test
    void nodeEventBlueprintGetsWorkspaceObservabilityModule() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/node-ts-event-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/observability-node");

        ObjectNode spec = (ObjectNode) loadSpec("node-ts-event-service.yaml");
        addMetricsCapability(spec, "org.forgex.observability.node");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");

        Map<String, byte[]> files = generator.generate(outcome.plan()).files();
        // The service package's source slot roots contributions under packages/service/src.
        assertThat(files.keySet())
                .contains(
                        "packages/service/src/observability/observability.ts",
                        "packages/service/src/observability/observability.test.ts")
                .doesNotContain("src/observability/observability.ts");
    }

    @Test
    void pythonServiceGetsObservabilityPackageAndPytestSuite() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/python-pytest-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/observability-python");

        ObjectNode spec = (ObjectNode) loadSpec("python-pytest-service-observability.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains(
                        "src/observability/__init__.py",
                        "src/observability/health.py",
                        "tests/observability/test_health.py");
        assertThat(text(files.get("src/observability/__init__.py")))
                .contains("from .health import HealthReport, MetricsSnapshot, ObservabilityRegistry");
        assertThat(text(files.get("src/observability/health.py")))
                .contains("class ObservabilityRegistry:")
                .contains("def health(self) -> HealthReport:")
                .contains("def render_prometheus(self) -> str:");
        assertThat(text(files.get("tests/observability/test_health.py")))
                .contains("from observability import ObservabilityRegistry")
                .contains("def test_reports_health_and_renders_counters_and_gauges()");
        assertThat(text(files.get("README.md")))
                .contains("## Observability (health and metrics)")
                .contains("ObservabilityRegistry");

        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
        writeZip("generated-python-observability-smoke.zip", generated.zip());
    }

    @Test
    void goServiceGetsObservabilityPackageAndGoTest() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/go-http-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/observability-go");

        ObjectNode spec = (ObjectNode) loadSpec("go-http-service-observability.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains(
                        "cmd/service/observability/observability.go",
                        "cmd/service/observability/observability_test.go");
        assertThat(text(files.get("cmd/service/observability/observability.go")))
                .contains("package observability")
                .contains("type Registry struct")
                .contains("func NewRegistry(service, version string) *Registry")
                .contains("func (r *Registry) RenderPrometheus() string");
        assertThat(text(files.get("cmd/service/observability/observability_test.go")))
                .contains("package observability")
                .contains("func TestHealthAndMetrics(t *testing.T)");
        assertThat(text(files.get("README.md")))
                .contains("## Observability (health and metrics)")
                .contains("cmd/service/observability/");

        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
        writeZip("generated-go-observability-smoke.zip", generated.zip());
    }

    private static void addMetricsCapability(ObjectNode spec, String providerId) {
        ArrayNode capabilities = spec.putArray("capabilities");
        ObjectNode selection = capabilities.addObject();
        selection.put("capability", "metrics");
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
            Path root = Files.createTempDirectory("forgex-observability-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

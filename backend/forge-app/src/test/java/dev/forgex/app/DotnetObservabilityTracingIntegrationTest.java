package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Opt-in .NET observability and distributed-tracing providers: the {@code metrics} and
 * {@code distributed-tracing} capabilities contribute C# modules through the dotnet-web-api
 * template source slot; nothing is generated unless the capability is selected.
 */
@SpringBootTest
class DotnetObservabilityTracingIntegrationTest {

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
    void dotnetObservabilityAndTracingModulesAreOptIn() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/dotnet-web-api");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/observability-dotnet");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/tracing-dotnet");

        JsonNode plain = loadSpec("dotnet-web-api.yaml");
        var plainOutcome = resolver.resolve(ProjectSpec.parse(plain), false);
        assertThat(plainOutcome.status())
                .as("diagnostics: %s", plainOutcome.diagnostics())
                .isEqualTo("valid");
        assertThat(generator.generate(plainOutcome.plan()).files().keySet())
                .noneMatch(path -> path.startsWith("Services/"));

        JsonNode observabilitySpec = loadSpec("dotnet-web-api-observability.yaml");
        var observabilityOutcome = resolver.resolve(ProjectSpec.parse(observabilitySpec), false);
        assertThat(observabilityOutcome.status())
                .as("diagnostics: %s", observabilityOutcome.diagnostics())
                .isEqualTo("valid");
        GeneratedProject observabilityProject = generator.generate(observabilityOutcome.plan());
        Map<String, byte[]> files = observabilityProject.files();
        assertThat(files.keySet()).contains("Services/Observability/Observability.cs");
        assertThat(text(files.get("Services/Observability/Observability.cs")))
                .contains("namespace ForgeX.Services.Observability;")
                .contains("public sealed record HealthReport")
                .contains("public sealed class ObservabilityRegistry")
                .contains("public void Increment(string name, long delta = 1)")
                .contains("public void Gauge(string name, double value)")
                .contains("public HealthReport Health()")
                .contains("public string RenderPrometheus()")
                .contains("forgex_events_total{name=\\\"");
        assertThat(text(files.get("README.md")))
                .contains("## Observability (health and metrics)")
                .contains("ObservabilityRegistry");
        assertThat(generator.generate(observabilityOutcome.plan()).zip()).isEqualTo(observabilityProject.zip());
        writeZip("generated-dotnet-observability-smoke.zip", observabilityProject.zip());

        JsonNode tracingSpec = loadSpec("dotnet-web-api-tracing.yaml");
        var tracingOutcome = resolver.resolve(ProjectSpec.parse(tracingSpec), false);
        assertThat(tracingOutcome.status())
                .as("diagnostics: %s", tracingOutcome.diagnostics())
                .isEqualTo("valid");
        GeneratedProject tracingProject = generator.generate(tracingOutcome.plan());
        Map<String, byte[]> tracingFiles = tracingProject.files();
        assertThat(tracingFiles.keySet()).contains("Services/Tracing/Tracing.cs");
        assertThat(text(tracingFiles.get("Services/Tracing/Tracing.cs")))
                .contains("namespace ForgeX.Services.Tracing;")
                .contains("public sealed record SpanContext")
                .contains("public static SpanContext? ParseTraceparent(string? header)")
                .contains("public static string FormatTraceparent(SpanContext context)")
                .contains("public sealed class Tracer")
                .contains("public object OtlpPayload(IReadOnlyList<Span> spans)")
                .contains("public sealed class OtlpHttpExporter")
                .contains("_endpoint + \"/v1/traces\"");
        assertThat(text(tracingFiles.get("README.md")))
                .contains("## Distributed tracing")
                .contains("OtlpHttpExporter");
        assertThat(generator.generate(tracingOutcome.plan()).zip()).isEqualTo(tracingProject.zip());
        writeZip("generated-dotnet-tracing-smoke.zip", tracingProject.zip());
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
            Path root = Files.createTempDirectory("forgex-dotnet-otel-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

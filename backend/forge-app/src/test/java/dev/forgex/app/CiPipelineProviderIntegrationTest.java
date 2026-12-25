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
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * V3.2 opt-in CI pipeline provider (ADR-046): selecting the {@code ci-pipeline} capability adds a
 * plain GitHub Actions workflow rendered from the project family's recorded build system; without
 * the selection the workflow is absent.
 */
@SpringBootTest
class CiPipelineProviderIntegrationTest {

    private static final String PROVIDER_ID = "org.forgex.ci.github-actions";
    private static final String WORKFLOW_PATH = ".github/workflows/ci.yml";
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

    static Stream<Arguments> families() {
        return Stream.of(
                Arguments.of(
                        "java-basic.yaml",
                        List.of("actions/setup-java@v4", "java-version: \"21\"", "mvn -B -ntp verify")),
                Arguments.of("kotlin-gradle-service.yaml", List.of("gradle/actions/setup-gradle@v4", "gradle build")),
                Arguments.of("node-ts-service.yaml", List.of("actions/setup-node@v4", "npm install", "npm test")),
                Arguments.of(
                        "python-pytest-service.yaml",
                        List.of("actions/setup-python@v5", "pytest==8.3.4", "python -m pytest")),
                Arguments.of("go-http-service.yaml", List.of("actions/setup-go@v5", "go test ./...")),
                Arguments.of("node-ts-event-service.yaml", List.of("actions/setup-node@v4", "npm install", "npm test")),
                Arguments.of("web-typescript-app.yaml", List.of("actions/setup-node@v4", "npm install", "npm test")),
                Arguments.of("dotnet-web-api.yaml", List.of("actions/setup-dotnet@v4", "dotnet build --nologo")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("families")
    void contributesAnOptInWorkflowMatchingTheBuildSystem(String fixture, List<String> expectedSnippets)
            throws Exception {
        String templateId = templateId(loadSpec(fixture));
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/" + shortName(templateId));
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/ci-github-actions");

        // Opt-in: without the capability selection no workflow is generated.
        JsonNode plainSpec = loadSpec(fixture);
        var plainOutcome = resolver.resolve(ProjectSpec.parse(plainSpec), false);
        assertThat(plainOutcome.status())
                .as("diagnostics: %s", plainOutcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(generator.generate(plainOutcome.plan()).files()).doesNotContainKey(WORKFLOW_PATH);

        // Selecting the capability contributes the workflow and a README section.
        ObjectNode spec = (ObjectNode) loadSpec(fixture);
        ArrayNode capabilities = spec.putArray("capabilities");
        ObjectNode selection = capabilities.addObject();
        selection.put("capability", "ci-pipeline");
        selection.put("selection", "primary");
        selection.putObject("provider").put("id", PROVIDER_ID).put("versionRange", "1.0.0");

        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");
        GeneratedProject generated = generator.generate(outcome.plan());
        assertThat(generated.files()).containsKey(WORKFLOW_PATH);

        String workflow = text(generated.files().get(WORKFLOW_PATH));
        assertThat(workflow)
                .contains("name: CI")
                .contains("actions/checkout@v4")
                .contains("permissions:\n  contents: read")
                .doesNotContain("Unsupported build system");
        for (String snippet : expectedSnippets) {
            assertThat(workflow).contains(snippet);
        }
        assertThat(text(generated.files().get("README.md")))
                .contains("## CI pipeline")
                .contains(".github/workflows/ci.yml");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
    }

    private JsonNode loadSpec(String fixture) throws IOException {
        return objectMapper.readTree(objectMapper.writeValueAsString(
                new org.yaml.snakeyaml.Yaml().load(Files.readString(repo("examples/projects/" + fixture)))));
    }

    private static String templateId(JsonNode spec) {
        return spec.path("template").path("id").asText();
    }

    private static String shortName(String templateId) {
        return templateId.substring(templateId.lastIndexOf('.') + 1);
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
            Path root = Files.createTempDirectory("forgex-ci-provider-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

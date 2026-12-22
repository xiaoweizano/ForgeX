package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * V3.0 Python pilot family (ADR-044): the built-in {@code python-pytest-service} template resolves
 * against the catalog's pip project family and generates a complete pytest-based Python project
 * (pyproject with the pinned test runner, sources and tests), deterministically. The plan's build
 * block comes from the family's catalog {@code buildVerification} entry.
 */
@SpringBootTest
class PythonPytestTemplateIntegrationTest {

    private static final String SPEC_YAML = """
        schemaVersion: "1"
        project:
          groupId: com.acme
          artifactId: python-service
          name: Python Service
          description: Plain Python service tested with pytest.
          packageName: com.acme.python
          version: 0.1.0
          javaVersion: "21"
        template:
          id: org.forgex.template.python-pytest-service
          versionRange: 1.0.0
        build:
          system: pip
          toolVersion: "3.12.x"
        capabilities: []
        output:
          fileName: python-service
        """;

    private static final Path TEST_ROOT = createTestRoot();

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
    void generatesADeterministicPytestProject() throws Exception {
        JsonNode spec =
                objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(SPEC_YAML)));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);

        // The python family is catalog-verified (real pytest smoke), so resolution is clean.
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(codes(outcome)).doesNotContain("COMPATIBILITY_UNVERIFIED", "PIP_UNSUPPORTED");
        assertThat(outcome.plan()).isNotNull();

        // The plan's build block is catalog-driven (ADR-044): the pip family verifies with python -m pytest.
        JsonNode build = outcome.plan().path("build");
        assertThat(build.path("system").asText()).isEqualTo("pip");
        assertThat(build.path("command")).extracting(JsonNode::asText).containsExactly("python", "-m", "pytest");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .containsExactlyInAnyOrder("README.md", "pyproject.toml", "src/main.py", "tests/test_main.py");

        String pyproject = text(files.get("pyproject.toml"));
        assertThat(pyproject)
                .contains("name = \"python-service\"")
                .contains("pytest==8.3.4")
                .contains("pythonpath = [\"src\"]");
        assertThat(text(files.get("src/main.py"))).contains("def greet(name):");
        assertThat(text(files.get("tests/test_main.py"))).contains("from main import greet");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        // Drop the ZIP for the optional real pytest smoke (see CHANGELOG).
        Path zipOut = Paths.get("target", "generated-python-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Python project ZIP written to " + zipOut);
    }

    private static java.util.List<String> codes(Resolver.ResolutionOutcome outcome) {
        return outcome.diagnostics().stream()
                .map(dev.forgex.core.resolver.PlanDiagnostic::code)
                .toList();
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-python-template-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

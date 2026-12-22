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
 * V3.0 Go pilot family (ADR-044): the built-in {@code go-http-service} template resolves against
 * the catalog's go project family and generates a complete standard-library Go service (go.mod,
 * main.go with a net/http handler and a table-driven go test), deterministically. The plan's
 * build block comes from the family's catalog {@code buildVerification} entry.
 */
@SpringBootTest
class GoHttpTemplateIntegrationTest {

    private static final String SPEC_YAML = """
        schemaVersion: "1"
        project:
          groupId: com.acme
          artifactId: go-service
          name: Go Service
          description: Plain Go standard-library HTTP service.
          packageName: com.acme.go
          version: 0.1.0
          javaVersion: "21"
        template:
          id: org.forgex.template.go-http-service
          versionRange: 1.0.0
        build:
          system: go
          toolVersion: "1.22.x"
        capabilities: []
        output:
          fileName: go-service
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
    void generatesADeterministicGoService() throws Exception {
        JsonNode spec =
                objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(SPEC_YAML)));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);

        // The go family is catalog-declared until the real go test smoke lands, so resolution
        // succeeds with the unverified-family warning.
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(codes(outcome)).contains("COMPATIBILITY_UNVERIFIED");
        assertThat(codes(outcome)).doesNotContain("GO_UNSUPPORTED");
        assertThat(outcome.plan()).isNotNull();

        // The plan's build block is catalog-driven (ADR-044): the go family verifies with go test ./...
        JsonNode build = outcome.plan().path("build");
        assertThat(build.path("system").asText()).isEqualTo("go");
        assertThat(build.path("command")).extracting(JsonNode::asText).containsExactly("go", "test", "./...");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .containsExactlyInAnyOrder("README.md", "go.mod", "cmd/service/main.go", "cmd/service/main_test.go");

        String goMod = text(files.get("go.mod"));
        assertThat(goMod).contains("module example.com/go-service", "go 1.22");
        assertThat(text(files.get("cmd/service/main.go"))).contains("func Greet(name string) string", "net/http");
        assertThat(text(files.get("cmd/service/main_test.go"))).contains("func TestGreet", "t.Run");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        // Drop the files for the optional real go test smoke (see CHANGELOG).
        Path zipOut = Paths.get("target", "generated-go-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Go project ZIP written to " + zipOut);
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
            Path root = Files.createTempDirectory("forgex-go-template-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

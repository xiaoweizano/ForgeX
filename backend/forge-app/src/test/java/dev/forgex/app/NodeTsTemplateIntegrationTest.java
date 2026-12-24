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
 * V3.0 Node.js/TypeScript pilot family (ADR-044): the built-in {@code node-ts-service} template
 * resolves against the catalog's npm project family and generates a complete npm/TypeScript
 * project (package.json with the pinned compiler, tsconfig, sources and built-in-runner tests),
 * deterministically. The plan's build block comes from the family's catalog
 * {@code buildVerification} entry.
 */
@SpringBootTest
class NodeTsTemplateIntegrationTest {

    private static final String SPEC_YAML = """
        schemaVersion: "1"
        project:
          groupId: com.acme
          artifactId: node-service
          name: Node Service
          description: Plain Node.js/TypeScript service built with npm.
          packageName: com.acme.node
          version: 0.1.0
          javaVersion: "21"
        template:
          id: org.forgex.template.node-ts-service
          versionRange: 1.0.0
        build:
          system: npm
          toolVersion: "22.x"
        capabilities: []
        output:
          fileName: node-service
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
    void generatesADeterministicNpmTypeScriptProject() throws Exception {
        JsonNode spec =
                objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(SPEC_YAML)));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);

        // The node family is catalog-verified (real npm smoke), so resolution is clean.
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(codes(outcome)).doesNotContain("COMPATIBILITY_UNVERIFIED", "NPM_UNSUPPORTED");
        assertThat(outcome.plan()).isNotNull();

        // The plan's build block is catalog-driven (ADR-044): the npm family verifies with npm test.
        JsonNode build = outcome.plan().path("build");
        assertThat(build.path("system").asText()).isEqualTo("npm");
        assertThat(build.path("command")).extracting(JsonNode::asText).containsExactly("npm", "test");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .containsExactlyInAnyOrder(
                        "README.md", "package.json", "tsconfig.json", "src/main.ts", "src/main.test.ts");

        String packageJson = text(files.get("package.json"));
        assertThat(packageJson)
                .contains("\"name\": \"node-service\"")
                .contains("\"@types/node\": \"22.15.3\"")
                .contains("\"typescript\": \"5.8.3\"")
                .contains("\"test\": \"npm run build && node --test \\\"dist/**/*.test.js\\\"\"");
        assertThat(text(files.get("src/main.ts")))
                .contains("export function greet(name: string | null | undefined): string");
        assertThat(text(files.get("src/main.test.ts")))
                .contains("import test from 'node:test'", "import { greet } from './main.js'");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        // Drop the ZIP for the optional real npm build smoke (see CHANGELOG).
        Path zipOut = Paths.get("target", "generated-node-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Node project ZIP written to " + zipOut);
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
            Path root = Files.createTempDirectory("forgex-node-template-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

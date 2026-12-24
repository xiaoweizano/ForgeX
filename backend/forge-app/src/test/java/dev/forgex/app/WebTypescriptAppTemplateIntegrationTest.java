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
 * V3.4 browser application family (ADR-048): {@code web-typescript-app} ships a static TypeScript
 * application with a DOM-free app module tested by node:test, a main module wiring it to an HTML
 * shell, and catalog-driven npm build verification.
 */
@SpringBootTest
class WebTypescriptAppTemplateIntegrationTest {

    private static final String SPEC_YAML = """
        schemaVersion: "1"
        project:
          groupId: com.acme
          artifactId: web-app
          name: Web App
          description: Static TypeScript browser application with a DOM-free app module.
          packageName: com.acme.webapp
          version: 0.1.0
          javaVersion: "21"
        template:
          id: org.forgex.template.web-typescript-app
          versionRange: 1.0.0
        build:
          system: npm
          toolVersion: "22.x"
        capabilities: []
        output:
          fileName: web-app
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
    void generatesADeterministicStaticTypeScriptBrowserApp() throws Exception {
        JsonNode spec =
                objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(SPEC_YAML)));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);

        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(outcome.diagnostics())
                .extracting(dev.forgex.core.resolver.PlanDiagnostic::code)
                .doesNotContain("COMPATIBILITY_UNVERIFIED", "NPM_UNSUPPORTED");
        assertThat(outcome.plan()).isNotNull();

        JsonNode build = outcome.plan().path("build");
        assertThat(build.path("system").asText()).isEqualTo("npm");
        assertThat(build.path("command")).extracting(JsonNode::asText).containsExactly("npm", "test");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .containsExactlyInAnyOrder(
                        "README.md",
                        "package.json",
                        "tsconfig.json",
                        "index.html",
                        "src/app.ts",
                        "src/main.ts",
                        "src/app.test.ts");

        assertThat(text(files.get("package.json")))
                .contains("\"name\": \"web-app\"")
                .contains("\"type\": \"module\"")
                .contains("\"build\": \"tsc\"")
                .contains("\"test\": \"npm run build && node --test \\\"dist/**/*.test.js\\\"\"")
                .contains("\"typescript\": \"5.8.3\"")
                .contains("\"@types/node\": \"22.15.3\"");
        assertThat(text(files.get("tsconfig.json")))
                .contains("\"module\": \"ES2022\"")
                .contains("\"lib\": [\"ES2022\", \"DOM\"]")
                .contains("\"outDir\": \"dist\"");
        assertThat(text(files.get("index.html")))
                .contains("<title>Web App</title>")
                .contains("<main id=\"app\"></main>")
                .contains("<script type=\"module\" src=\"./dist/main.js\"></script>");
        assertThat(text(files.get("src/app.ts")))
                .contains("export interface AppState")
                .contains("export function createState(title: string): AppState")
                .contains("export function addItem(state: AppState, title: string): AppState")
                .contains("export function toggleItem(state: AppState, id: number): AppState")
                .contains("export function remaining(state: AppState): number");
        assertThat(text(files.get("src/main.ts")))
                .contains("from './app.js'")
                .contains("document.getElementById('app')")
                .contains("addEventListener('submit'")
                .doesNotContain("node:test");
        assertThat(text(files.get("src/app.test.ts")))
                .contains("import test from 'node:test'")
                .contains("from './app.js'")
                .contains("toggling an item updates remaining without mutating the previous state");
        assertThat(text(files.get("README.md")))
                .contains("Static TypeScript browser application")
                .contains("npm test");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-web-app-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Web app ZIP written to " + zipOut);
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-web-app-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

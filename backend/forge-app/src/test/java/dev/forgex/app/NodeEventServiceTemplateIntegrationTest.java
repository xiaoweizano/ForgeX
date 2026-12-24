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
 * V3.2 event-driven blueprint family (ADR-046): {@code node-ts-event-service} is a multi-module
 * npm workspaces template (event-bus + service packages) with its own handler/source slots,
 * resolved as a catalog project family with catalog-driven npm build verification.
 */
@SpringBootTest
class NodeEventServiceTemplateIntegrationTest {

    private static final String SPEC_YAML = """
        schemaVersion: "1"
        project:
          groupId: com.acme
          artifactId: event-service
          name: Event Service
          description: Event-driven service blueprint built as an npm workspaces monorepo.
          packageName: com.acme.events
          version: 0.1.0
          javaVersion: "21"
        template:
          id: org.forgex.template.node-ts-event-service
          versionRange: 1.0.0
        build:
          system: npm
          toolVersion: "22.x"
        capabilities: []
        output:
          fileName: event-service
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
    void generatesADeterministicMultiPackageEventService() throws Exception {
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
                        "tsconfig.base.json",
                        "packages/event-bus/package.json",
                        "packages/event-bus/tsconfig.json",
                        "packages/event-bus/src/index.ts",
                        "packages/event-bus/src/bus.ts",
                        "packages/event-bus/src/bus.test.ts",
                        "packages/service/package.json",
                        "packages/service/tsconfig.json",
                        "packages/service/src/handlers/order-handlers.ts",
                        "packages/service/src/main.ts",
                        "packages/service/src/main.test.ts");

        String rootPackageJson = text(files.get("package.json"));
        assertThat(rootPackageJson)
                .contains("\"name\": \"event-service\"")
                .contains("\"workspaces\": [")
                .contains("\"packages/*\"")
                .contains(
                        "\"build\": \"npm run build -w event-service-event-bus && npm run build -w event-service-service\"")
                .contains("\"test\": \"npm run build && node --test \\\"packages/*/dist/**/*.test.js\\\"\"")
                .contains("\"typescript\": \"5.8.3\"")
                .contains("\"@types/node\": \"22.15.3\"");
        assertThat(text(files.get("packages/event-bus/package.json")))
                .contains("\"name\": \"event-service-event-bus\"")
                .contains("\"main\": \"dist/index.js\"")
                .contains("\"types\": \"dist/index.d.ts\"");
        assertThat(text(files.get("packages/service/package.json")))
                .contains("\"name\": \"event-service-service\"")
                .contains("\"event-service-event-bus\": \"0.1.0\"");

        String bus = text(files.get("packages/event-bus/src/bus.ts"));
        assertThat(bus)
                .contains("export interface EventEnvelope<T = unknown>")
                .contains("export class EventBus")
                .contains("async publish<T>")
                .contains("deadLettersSnapshot(): readonly DeadLetter[]")
                .contains("randomUUID()");
        String handlers = text(files.get("packages/service/src/handlers/order-handlers.ts"));
        assertThat(handlers)
                .contains("from 'event-service-event-bus'")
                .contains("export function registerOrderHandlers(bus: EventBus)")
                .contains("'order.created'");
        String main = text(files.get("packages/service/src/main.ts"));
        assertThat(main)
                .contains("from 'event-service-event-bus'")
                .contains("from './handlers/order-handlers'")
                .contains("if (require.main === module)");
        assertThat(text(files.get("packages/event-bus/src/bus.test.ts")))
                .contains("import test from 'node:test'")
                .contains("isolates failing handlers and records dead letters");
        assertThat(text(files.get("packages/service/src/main.test.ts")))
                .contains("routes order.created events through the default handlers");
        assertThat(text(files.get("README.md")))
                .contains("Event-driven service blueprint")
                .contains("packages/event-bus")
                .contains("packages/service");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-node-event-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Node event service ZIP written to " + zipOut);
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-node-event-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

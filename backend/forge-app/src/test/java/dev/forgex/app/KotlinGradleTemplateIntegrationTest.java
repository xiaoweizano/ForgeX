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
 * V3.0 Kotlin/JVM pilot family (ADR-044): the built-in {@code kotlin-gradle-service} template
 * resolves against the catalog's Kotlin project family, generates a complete Gradle Kotlin DSL
 * project (settings, build script, sources and tests) and stays deterministic. The plan's build
 * block comes from the family's catalog {@code buildVerification} entry.
 */
@SpringBootTest
class KotlinGradleTemplateIntegrationTest {

    private static final String SPEC_YAML = """
        schemaVersion: "1"
        project:
          groupId: com.acme
          artifactId: kotlin-service
          name: Kotlin Service
          description: Plain Kotlin/JVM service built with Gradle.
          packageName: com.acme.kotlin
          version: 0.1.0
          javaVersion: "21"
        template:
          id: org.forgex.template.kotlin-gradle-service
          versionRange: 1.0.0
        build:
          system: gradle
          toolVersion: "8.14.x"
        capabilities: []
        output:
          fileName: kotlin-service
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
    void generatesADeterministicGradleKotlinProject() throws Exception {
        JsonNode spec =
                objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(SPEC_YAML)));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);

        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(outcome.plan()).isNotNull();

        // The plan's build block is catalog-driven (ADR-044): the Kotlin family verifies with Gradle.
        JsonNode build = outcome.plan().path("build");
        assertThat(build.path("system").asText()).isEqualTo("gradle");
        assertThat(build.path("command")).extracting(JsonNode::asText).containsExactly("gradle", "build");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .containsExactlyInAnyOrder(
                        "README.md",
                        "build.gradle.kts",
                        "settings.gradle.kts",
                        "src/main/kotlin/com/acme/kotlin/Application.kt",
                        "src/test/kotlin/com/acme/kotlin/ApplicationTest.kt");

        String buildScript = text(files.get("build.gradle.kts"));
        assertThat(buildScript)
                .contains("kotlin(\"jvm\") version \"2.1.21\"")
                .contains("group = \"com.acme\"")
                .contains("useJUnitPlatform()");
        assertThat(text(files.get("settings.gradle.kts"))).contains("rootProject.name = \"kotlin-service\"");
        assertThat(text(files.get("src/main/kotlin/com/acme/kotlin/Application.kt")))
                .startsWith("package com.acme.kotlin")
                .contains("fun greet(name: String?): String");
        assertThat(text(files.get("src/test/kotlin/com/acme/kotlin/ApplicationTest.kt")))
                .contains("import kotlin.test.Test", "class ApplicationTest");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        // Drop the ZIP for the optional real Gradle build smoke (see CHANGELOG).
        Path zipOut = Paths.get("target", "generated-kotlin-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Kotlin project ZIP written to " + zipOut);
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-kotlin-template-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

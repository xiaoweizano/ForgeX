package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.resolver.Resolver;
import java.io.IOException;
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
 * Sprint 4 end-to-end engine test: resolve the frozen fixture against the seeded builtin packages,
 * render the plan and assemble the deterministic ZIP. Also writes the ZIP under target/ so a human
 * can run a real Maven build on the generated project.
 */
@SpringBootTest
class GeneratorEndToEndTest {

    private static final Path FIXTURE = fixture();

    @Autowired
    Resolver resolver;

    @Autowired
    Generator generator;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add(
                "forgex.storage.root", () -> createTestRoot().resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(createTestRoot().resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void generatesDeterministicZipFromFixture() throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> fixture = yaml.load(Files.readString(FIXTURE));
        String specJson = objectMapper.writeValueAsString(java.util.Map.of("spec", fixture));
        JsonNode spec = objectMapper.readTree(specJson).get("spec");

        Resolver.ResolutionOutcome outcome = resolver.resolve(dev.forgex.core.resolver.ProjectSpec.parse(spec), false);
        assertThat(outcome.status()).isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject first = generator.generate(outcome.plan());
        GeneratedProject second = generator.generate(outcome.plan());

        assertThat(first.files())
                .containsKeys(
                        "pom.xml",
                        ".gitignore",
                        "src/main/java/com/acme/demo/Application.java",
                        "src/main/resources/application.yml",
                        "src/main/java/com/acme/demo/auth/SaTokenAuthenticationConfig.java",
                        "README.md");
        assertThat(unzipEntries(first.zip())).containsKey(Generator.REPORT_PATH);
        assertThat(first.zip()).isEqualTo(second.zip());

        String pom = new String(first.files().get("pom.xml"), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(pom).contains("<artifactId>spring-boot-starter-parent</artifactId>");
        assertThat(pom).contains("<artifactId>sa-token-spring-boot3-starter</artifactId>");
        assertThat(pom).contains("<version>1.46.0</version>");

        Path zipOut = Paths.get("target", "generated-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, first.zip());
        System.out.println("Generated project ZIP written to " + zipOut);
    }

    private static java.util.Map<String, byte[]> unzipEntries(byte[] zip) throws IOException {
        java.util.Map<String, byte[]> entries = new java.util.HashMap<>();
        try (var stream = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                entries.put(entry.getName(), stream.readAllBytes());
            }
        }
        return entries;
    }

    private static Path fixture() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "projects", "spring-boot-web-sa-token.yaml")
                .toAbsolutePath()
                .normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-generator-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create generator test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}

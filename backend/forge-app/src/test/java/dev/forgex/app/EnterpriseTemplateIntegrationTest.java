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
 * Sprint 13: the Spring Boot Enterprise template with the full capability set that the V1 roadmap
 * lists (authentication, RBAC, audit, caching, API documentation) — the enterprise acceptance
 * scenario on the embedded H2 database.
 */
@SpringBootTest
class EnterpriseTemplateIntegrationTest {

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
    void generatesEnterpriseProjectWithFullCapabilitySet() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-enterprise");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/sa-token-full");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/rbac");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/audit-http");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/caffeine");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/springdoc");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-enterprise.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files)
                .containsKeys(
                        "pom.xml",
                        "Dockerfile",
                        ".github/workflows/ci.yml",
                        "src/main/java/com/acme/enterprise/Application.java",
                        "src/main/java/com/acme/enterprise/auth/SaTokenLoginController.java",
                        "src/main/java/com/acme/enterprise/rbac/RbacService.java",
                        "src/main/java/com/acme/enterprise/audit/AuditQueryController.java",
                        "src/main/java/com/acme/enterprise/cache/CaffeineCacheConfiguration.java",
                        "src/main/java/com/acme/enterprise/docs/OpenApiDocumentationConfig.java",
                        "src/main/resources/application.yml");
        String pom = text(files.get("pom.xml"));
        assertThat(pom)
                .contains(
                        "spring-boot-starter-web",
                        "spring-boot-starter-data-jpa",
                        "sa-token-spring-boot3-starter",
                        "caffeine",
                        "springdoc-openapi-starter-webmvc-ui");
        String config = text(files.get("src/main/resources/application.yml"));
        assertThat(config)
                .contains(
                        "type: com.zaxxer.hikari.HikariDataSource",
                        "maximum-pool-size",
                        "sa-token:",
                        "rbac:",
                        "audit:",
                        "cache:",
                        "springdoc:",
                        "graceful",
                        "probes:");
        String dockerfile = text(files.get("Dockerfile"));
        assertThat(dockerfile).contains("eclipse-temurin:21-jre", "USER app").doesNotContain("TODO");
        String readme = text(files.get("README.md"));
        assertThat(readme)
                .contains(
                        "forgex:begin:org.forgex.auth.sa-token",
                        "forgex:begin:org.forgex.authorization.rbac",
                        "forgex:begin:org.forgex.audit.http",
                        "forgex:begin:org.forgex.cache.caffeine",
                        "forgex:begin:org.forgex.documentation.springdoc");

        // Deterministic output for the full enterprise combination.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-enterprise-full-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Enterprise full project ZIP written to " + zipOut);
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
            Path root = Files.createTempDirectory("forgex-enterprise-template-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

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
 * Sprint 10: the HTTP audit-trail provider combined with authentication (Sa-Token) on the JPA
 * template — resolution and rendering of the interceptor, record entity, query API and masked
 * configuration.
 */
@SpringBootTest
class AuditProviderIntegrationTest {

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
    void rendersHttpAuditTrailWithAuthenticationOnTheJpaTemplate() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/sa-token-full");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/audit-http");

        String specJson = """
                {
                  "schemaVersion": "1",
                  "template": {"id": "org.forgex.template.spring-boot-jpa", "versionRange": "1.0.0"},
                  "project": {"groupId": "com.acme", "artifactId": "audited-api", "name": "Audited Api",
                    "description": "An API with a request-scoped audit trail.",
                    "packageName": "com.acme.secure", "version": "0.1.0", "javaVersion": "21"},
                  "build": {"system": "maven", "toolVersion": "3.9.x"},
                  "capabilities": [
                    {"capability": "authentication", "selection": "primary",
                     "provider": {"id": "org.forgex.auth.sa-token", "versionRange": "2.0.1"},
                     "configuration": {"tokenName": "forge-token", "timeoutSeconds": 86400,
                       "maxLoginAttempts": 5, "lockSeconds": 900, "minPasswordLength": 10}},
                    {"capability": "audit", "selection": "primary",
                     "provider": {"id": "org.forgex.audit.http", "versionRange": "1.0.0"},
                     "configuration": {"loginPath": "/api/auth/login", "retentionDays": 180,
                       "maskedParameters": "password,passwordHash,token,secret"}}
                  ]
                }
                """;
        JsonNode spec = objectMapper.readTree(specJson);
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files)
                .containsKeys(
                        "src/main/java/com/acme/secure/audit/HttpAuditInterceptor.java",
                        "src/main/java/com/acme/secure/audit/AuditRecord.java",
                        "src/main/java/com/acme/secure/audit/AuditRecordRepository.java",
                        "src/main/java/com/acme/secure/audit/AuditService.java",
                        "src/main/java/com/acme/secure/audit/AuditQueryController.java",
                        "src/main/java/com/acme/secure/audit/AuditConfiguration.java");
        String interceptor = text(files.get("src/main/java/com/acme/secure/audit/HttpAuditInterceptor.java"));
        assertThat(interceptor).contains("login", "afterCompletion", "auditService.record");
        String config = text(files.get("src/main/resources/application.yml"));
        assertThat(config).contains("audit:", "login-path: /api/auth/login", "masked-parameters");
        String readme = text(files.get("README.md"));
        assertThat(readme).contains("forgex:begin:org.forgex.audit.http");
        assertThat(readme).contains("forgex:begin:org.forgex.auth.sa-token");

        Path zipOut = Paths.get("target", "generated-audit-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Audited project ZIP written to " + zipOut);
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
            Path root = Files.createTempDirectory("forgex-audit-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

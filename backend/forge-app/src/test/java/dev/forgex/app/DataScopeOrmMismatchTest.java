package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageLifecycleService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import java.io.IOException;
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
 * TESTING_ACCEPTANCE scenario 11: a data-scope provider selected on a non-MyBatis-Plus template must
 * be blocked, because its interceptor is ORM specific. A template-provided `orm` capability is
 * structurally satisfied without any provider, so the provider requirement must name the
 * implementing packages explicitly.
 */
@SpringBootTest
class DataScopeOrmMismatchTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    PackageImportService importService;

    @Autowired
    PackageLifecycleService lifecycleService;

    @Autowired
    Resolver resolver;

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
    void dataScopeOnJpaTemplateIsBlocked() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/sa-token-full");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/data-scope-mybatis-plus");

        String specJson = """
                {
                  "schemaVersion": "1",
                  "template": {"id": "org.forgex.template.spring-boot-jpa", "versionRange": "1.0.0"},
                  "project": {"groupId": "com.acme", "artifactId": "bad-scope", "name": "Bad Scope",
                    "packageName": "com.acme.badscope", "version": "0.1.0", "javaVersion": "21"},
                  "build": {"system": "maven", "toolVersion": "3.9.x"},
                  "capabilities": [
                    {"capability": "authentication", "selection": "primary",
                     "provider": {"id": "org.forgex.auth.sa-token", "versionRange": "2.0.1"}},
                    {"capability": "data-scope", "selection": "primary",
                     "provider": {"id": "org.forgex.data-scope.mybatis-plus", "versionRange": "1.2.0"},
                     "configuration": {"tableAlias": "t", "departmentColumn": "dept_id",
                       "ownerColumn": "create_by", "enabled": true}}
                  ]
                }
                """;
        JsonNode spec = objectMapper.readTree(specJson);
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("blocked");
        // The ORM-specific provider is rejected by its template compatibility declaration: it only
        // supports MyBatis-Plus templates, and a template's structural `orm` never satisfies an
        // implementation that names specific providers.
        assertThat(outcome.diagnostics())
                .anyMatch(diagnostic -> "PROVIDER_COMPATIBILITY_MISMATCH".equals(diagnostic.code()));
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

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-scope-mismatch-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

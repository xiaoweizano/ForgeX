package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Sprint 10: the Spring Security authentication provider. Verifies the provider import and
 * generation with the JPA template, and the TESTING_ACCEPTANCE scenario 10 conflict: selecting
 * Sa-Token and Spring Security as primary authentication at the same time must be blocked by the
 * declared mutual-exclusion rule.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SpringSecurityProviderIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    dev.forgex.core.packages.PackageImportService importService;

    @Autowired
    dev.forgex.core.packages.PackageLifecycleService lifecycleService;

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
    void springSecurityProviderImportsAndResolvesWithTheJpaTemplate() throws Exception {
        importAndEnable("templates", "examples/packages/templates/spring-boot-jpa");
        importAndEnable("providers", "examples/packages/providers/spring-security");

        MvcResult result = mockMvc.perform(get("/api/v1/providers")
                        .param("capability", "authentication")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("items");
        boolean found = false;
        for (JsonNode item : items) {
            if ("org.forgex.auth.spring-security".equals(item.path("id").asText())) {
                found = true;
                assertThat(item.path("lifecycleStatus").asText()).isEqualTo("ENABLED");
            }
        }
        assertThat(found).as("spring-security provider must be enabled").isTrue();

        String body = """
                {
                  "spec": {
                    "schemaVersion": "1",
                    "template": {"id": "org.forgex.template.spring-boot-jpa", "versionRange": "1.0.0"},
                    "project": {"groupId": "com.acme", "artifactId": "secured-jpa", "name": "Secured Jpa",
                      "packageName": "com.acme.securedjpa", "version": "0.1.0", "javaVersion": "21"},
                    "build": {"system": "maven", "toolVersion": "3.9.x"},
                    "capabilities": [
                      {"capability": "authentication", "selection": "primary",
                       "provider": {"id": "org.forgex.auth.spring-security", "versionRange": "1.0.0"},
                       "configuration": {"sessionTimeoutMinutes": 720, "maxLoginAttempts": 5,
                         "lockSeconds": 900, "minPasswordLength": 10}}
                    ]
                  },
                  "acknowledgedWarnings": []
                }
                """;
        mockMvc.perform(post("/api/v1/generations/resolve")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("warning"))
                .andExpect(jsonPath("$.data.dependencies[?(@.artifactId=='spring-boot-starter-security')]")
                        .exists());
        // The generated plan carries the provider's contributions.
        MvcResult generation = mockMvc.perform(post("/api/v1/generations")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        JsonNode job = objectMapper.readTree(generation.getResponse().getContentAsString());
        assertThat(job.path("data").path("planHash").asText()).isNotBlank();
    }

    @Test
    void saTokenAndSpringSecurityPrimariesAreBlockedByMutualExclusion() throws Exception {
        importAndEnable("templates", "examples/packages/templates/spring-boot-jpa");
        importAndEnable("providers", "examples/packages/providers/sa-token-full");
        importAndEnable("providers", "examples/packages/providers/spring-security");

        String body = """
                {
                  "spec": {
                    "schemaVersion": "1",
                    "template": {"id": "org.forgex.template.spring-boot-jpa", "versionRange": "1.0.0"},
                    "project": {"groupId": "com.acme", "artifactId": "dual-auth", "name": "Dual Auth",
                      "packageName": "com.acme.dualauth", "version": "0.1.0", "javaVersion": "21"},
                    "build": {"system": "maven", "toolVersion": "3.9.x"},
                    "capabilities": [
                      {"capability": "authentication", "selection": "primary",
                       "provider": {"id": "org.forgex.auth.sa-token", "versionRange": "2.0.1"}},
                      {"capability": "authentication", "selection": "primary",
                       "provider": {"id": "org.forgex.auth.spring-security", "versionRange": "1.0.0"}}
                    ]
                  },
                  "acknowledgedWarnings": []
                }
                """;
        mockMvc.perform(post("/api/v1/generations/resolve")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("blocked"))
                .andExpect(jsonPath("$.data.diagnostics[?(@.code=='CAPABILITY_MULTIPLE_PRIMARY')]")
                        .exists());
    }

    private void importAndEnable(String type, String directory) throws IOException {
        Map<String, byte[]> files = new java.util.HashMap<>();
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
        byte[] archive = dev.forgex.core.packages.DeterministicZip.build(files);
        dev.forgex.core.packages.PackageType packageType = "providers".equals(type)
                ? dev.forgex.core.packages.PackageType.PROVIDER
                : dev.forgex.core.packages.PackageType.TEMPLATE;
        var result = importService.importPackage(new dev.forgex.core.packages.ImportCommand(
                packageType,
                archive,
                null,
                dev.forgex.core.packages.PackageSourceType.UPLOAD,
                null,
                null,
                "test",
                null,
                false));
        org.assertj.core.api.Assertions.assertThat(
                        result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
        lifecycleService.enable(
                packageType, result.record().packageId(), result.record().version(), "test", null);
    }

    private static Path repo(String relative) {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, relative).toAbsolutePath().normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-springsec-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

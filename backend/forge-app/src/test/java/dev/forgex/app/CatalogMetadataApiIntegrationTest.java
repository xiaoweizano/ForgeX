package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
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
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * V2.2 catalog discovery metadata: package summaries and versions carry license, publisher and
 * deprecation metadata; the catalog filters by publisher and license; deprecated packages resolve
 * with a PACKAGE_DEPRECATED warning.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CatalogMetadataApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();
    private static final String ADMIN_PASSWORD = "catalog-meta-admin-pw";
    private static final String PROVIDER_ID = "org.forgex.auth.sa-token";
    private static final String PUBLISHER_ID = "com.acme.publishing";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "catalog-meta-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void catalogExposesMetadataAndFiltersByPublisherAndLicense() throws Exception {
        Session admin = login("catalog-meta-admin", ADMIN_PASSWORD);

        // The built-in catalog exposes license metadata; publisher is absent without a signing block.
        mockMvc.perform(get("/api/v1/providers").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].metadata.license").value("Apache-2.0"))
                .andExpect(
                        jsonPath("$.data.items[0].metadata.deprecationStatus").doesNotExist());
        mockMvc.perform(get("/api/v1/templates").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].metadata.license").value("Apache-2.0"));

        // Import and enable a deprecated provider version.
        String version = "9.5.1-meta.1";
        mockMvc.perform(multipart("/api/v1/packages/providers/import")
                        .file(new MockMultipartFile(
                                "file", "sa-token.zip", "application/zip", providerArchive(version, true)))
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/packages/provider/" + PROVIDER_ID + "/rollback")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"" + version + "\"}"))
                .andExpect(status().isOk());

        // The summary and the version list carry the deprecation metadata.
        MvcResult providers = mockMvc.perform(get("/api/v1/providers").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        boolean foundSummary = false;
        for (JsonNode item : objectMapper
                .readTree(providers.getResponse().getContentAsString())
                .path("data")
                .path("items")) {
            if (PROVIDER_ID.equals(item.path("id").asText())) {
                foundSummary = true;
                assertThat(item.path("metadata").path("deprecationStatus").asText())
                        .isEqualTo("deprecated");
                assertThat(item.path("metadata").path("deprecationMessage").asText())
                        .isEqualTo("Use the v2 provider.");
                assertThat(item.path("metadata").path("replacementId").asText())
                        .isEqualTo("org.forgex.auth.sa-token-v2");
                assertThat(item.path("metadata").path("tags").toString())
                        .contains("auth")
                        .contains("token");
            }
        }
        assertThat(foundSummary).isTrue();

        MvcResult versions = mockMvc.perform(
                        get("/api/v1/providers/" + PROVIDER_ID + "/versions").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        boolean foundVersionMetadata = false;
        for (JsonNode item : objectMapper
                .readTree(versions.getResponse().getContentAsString())
                .path("data")
                .path("items")) {
            if (version.equals(item.path("version").asText())) {
                foundVersionMetadata = true;
                assertThat(item.path("metadata").path("license").asText()).isEqualTo("Apache-2.0");
                assertThat(item.path("metadata").path("deprecationStatus").asText())
                        .isEqualTo("deprecated");
            }
        }
        assertThat(foundVersionMetadata).isTrue();

        // License filters narrow the catalog (case-insensitive); unknown values return nothing.
        // Publisher filters match the manifest signing publisherId, which this package does not declare.
        mockMvc.perform(get("/api/v1/providers").param("license", "apache-2.0").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));
        mockMvc.perform(get("/api/v1/providers").param("license", "MIT").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(0));
        mockMvc.perform(get("/api/v1/providers")
                        .param("publisher", PUBLISHER_ID)
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(0));
        mockMvc.perform(get("/api/v1/providers")
                        .param("publisher", "Bad Publisher!")
                        .cookie(admin.cookie()))
                .andExpect(status().isBadRequest());

        // Discovery tag filters narrow the catalog (case-insensitive); invalid tags are rejected.
        mockMvc.perform(get("/api/v1/providers").param("tag", "auth").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));
        mockMvc.perform(get("/api/v1/providers").param("tag", "TOKEN").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));
        mockMvc.perform(get("/api/v1/providers").param("tag", "missing").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(0));
        mockMvc.perform(get("/api/v1/providers").param("tag", "Bad Tag!").cookie(admin.cookie()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/templates").param("tag", "missing").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(0));
        mockMvc.perform(get("/api/v1/templates").param("tag", "Bad Tag!").cookie(admin.cookie()))
                .andExpect(status().isBadRequest());

        // Resolving with the deprecated provider yields a PACKAGE_DEPRECATED warning.
        MvcResult resolved = mockMvc.perform(post("/api/v1/generations/resolve")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"spec\":" + specJson() + "}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode outcome = objectMapper
                .readTree(resolved.getResponse().getContentAsString())
                .path("data");
        assertThat(outcome.path("status").asText()).isEqualTo("warning");
        assertThat(outcome.toString()).contains("PACKAGE_DEPRECATED").contains("sa-token-v2");
    }

    private byte[] providerArchive(String version, boolean signedAndDeprecated) throws IOException {
        Path example = Paths.get(System.getProperty("forgex.repo.root", "../.."))
                .toAbsolutePath()
                .normalize()
                .resolve("examples/packages/providers/sa-token");
        Map<String, byte[]> files = new HashMap<>();
        try (Stream<Path> walk = Files.walk(example)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(example.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        String manifest = new String(files.get("provider.yaml"), StandardCharsets.UTF_8)
                .replace("version: 1.0.0", "version: " + version);
        if (signedAndDeprecated) {
            manifest = manifest
                    + "\ndeprecation:\n"
                    + "  status: deprecated\n"
                    + "  message: Use the v2 provider.\n"
                    + "  replacementId: org.forgex.auth.sa-token-v2\n"
                    + "tags:\n"
                    + "  - auth\n"
                    + "  - token\n";
        }
        files.put("provider.yaml", manifest.getBytes(StandardCharsets.UTF_8));
        return DeterministicZip.build(files);
    }

    private String specJson() throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        Object spec = yaml.load(Files.readString(FIXTURE));
        @SuppressWarnings("unchecked")
        Map<String, Object> capabilities =
                (Map<String, Object>) ((java.util.List<?>) ((Map<String, Object>) spec).get("capabilities")).get(0);
        @SuppressWarnings("unchecked")
        Map<String, Object> provider = (Map<String, Object>) capabilities.get("provider");
        // Prerelease versions only match ranges that mention the prerelease explicitly.
        provider.put("versionRange", "9.5.1-meta.1");
        return objectMapper.writeValueAsString(spec);
    }

    private Session login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new Session(
                result.getResponse().getCookie("FORGEX_SESSION"),
                body.path("data").path("csrfToken").asText());
    }

    private record Session(Cookie cookie, String csrf) {}

    private static Path fixture() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "projects", "spring-boot-web-sa-token.yaml")
                .toAbsolutePath()
                .normalize();
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-catalog-meta-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

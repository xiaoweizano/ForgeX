package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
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
 * V2.1 offline / air-gapped package catalog: administrators export the enabled catalog as one
 * deterministic bundle and import bundles through the regular package pipeline.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OfflineCatalogApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "offline-admin-pw";
    private static final String MEMBER_PASSWORD = "offline-member-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "offline-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void exportsTheEnabledCatalogAndImportsBundlesThroughTheRegularPipeline() throws Exception {
        Session admin = login("offline-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "offline-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("offline-member", MEMBER_PASSWORD);

        // Members cannot export the catalog bundle.
        mockMvc.perform(get("/api/v1/packages/offline-catalog/export").cookie(member.cookie()))
                .andExpect(status().isForbidden());

        // The administrator exports a deterministic bundle of every enabled package.
        MvcResult exported = mockMvc.perform(
                        get("/api/v1/packages/offline-catalog/export").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Disposition", "attachment; filename=\"forgex-offline-catalog.zip\""))
                .andReturn();
        byte[] bundle = exported.getResponse().getContentAsByteArray();
        assertThat(exported.getResponse().getHeader("X-Bundle-SHA256")).matches("^[a-f0-9]{64}$");
        assertThat(Integer.parseInt(exported.getResponse().getHeader("X-Package-Count")))
                .isGreaterThanOrEqualTo(3);

        Map<String, byte[]> entries = unzip(bundle);
        assertThat(entries).containsKey("catalog.json");
        JsonNode manifest = objectMapper.readTree(new String(entries.get("catalog.json"), StandardCharsets.UTF_8));
        assertThat(manifest.path("format").asText()).isEqualTo("forgex.offline-catalog");
        assertThat(manifest.path("formatVersion").asInt()).isEqualTo(1);
        assertThat(manifest.path("packages").size())
                .isEqualTo(Integer.parseInt(exported.getResponse().getHeader("X-Package-Count")));
        for (JsonNode entry : manifest.path("packages")) {
            assertThat(entries).containsKey(entry.path("path").asText());
        }
        // The same catalog exports byte-identically.
        byte[] second = mockMvc.perform(
                        get("/api/v1/packages/offline-catalog/export").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(second).isEqualTo(bundle);

        // Re-importing the same bundle is idempotent: every package is identical.
        MvcResult reimport =
                importBundle(member, bundle).andExpect(status().isCreated()).andReturn();
        JsonNode reimportData = objectMapper
                .readTree(reimport.getResponse().getContentAsString())
                .path("data");
        assertThat(reimportData.path("total").asInt())
                .isEqualTo(manifest.path("packages").size());
        assertThat(reimportData.path("imported").asInt()).isZero();
        assertThat(reimportData.path("idempotent").asInt())
                .isEqualTo(manifest.path("packages").size());
        assertThat(reimportData.path("failed").asInt()).isZero();

        // A new package in the bundle arrives DISABLED + UNTRUSTED, exactly like an upload.
        String newVersion = "9.6.1-offline.1";
        Map<String, byte[]> fresh = new HashMap<>(entries);
        byte[] providerArchive = modifiedProviderArchive(entries, newVersion);
        String providerPath = "packages/provider/org.forgex.auth.sa-token/" + newVersion + ".zip";
        fresh.put(providerPath, providerArchive);
        JsonNode freshManifest = manifest.deepCopy();
        ((com.fasterxml.jackson.databind.node.ArrayNode) freshManifest.path("packages"))
                .addObject()
                .put("type", "provider")
                .put("id", "org.forgex.auth.sa-token")
                .put("version", newVersion)
                .put("archiveSha256", dev.forgex.common.hash.Sha256.hex(providerArchive))
                .put("path", providerPath);
        fresh.put("catalog.json", objectMapper.writeValueAsBytes(freshManifest));
        byte[] freshBundle = DeterministicZip.build(fresh);

        MvcResult imported = importBundle(member, freshBundle)
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode importedData = objectMapper
                .readTree(imported.getResponse().getContentAsString())
                .path("data");
        assertThat(importedData.path("imported").asInt()).isEqualTo(1);
        assertThat(importedData.path("failed").asInt()).isZero();
        assertThat(importedData.toString()).contains(newVersion).contains("\"outcome\":\"OK\"");

        MvcResult versions = mockMvc.perform(get("/api/v1/providers/org.forgex.auth.sa-token/versions")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        boolean found = false;
        for (JsonNode item : objectMapper
                .readTree(versions.getResponse().getContentAsString())
                .path("data")
                .path("items")) {
            if (newVersion.equals(item.path("version").asText())) {
                found = true;
                assertThat(item.path("lifecycleStatus").asText()).isEqualTo("DISABLED");
                assertThat(item.path("trustLevel").asText()).isEqualTo("UNTRUSTED");
            }
        }
        assertThat(found).isTrue();

        // A tampered archive checksum fails only that package; a missing manifest fails the bundle.
        Map<String, byte[]> tampered = new HashMap<>(entries);
        JsonNode tamperedManifest = manifest.deepCopy();
        for (JsonNode entry : tamperedManifest.path("packages")) {
            if ("provider".equals(entry.path("type").asText())) {
                ((com.fasterxml.jackson.databind.node.ObjectNode) entry).put("archiveSha256", "0".repeat(64));
                break;
            }
        }
        tampered.put("catalog.json", objectMapper.writeValueAsBytes(tamperedManifest));
        MvcResult tamperedResult = importBundle(admin, DeterministicZip.build(tampered))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode tamperedData = objectMapper
                .readTree(tamperedResult.getResponse().getContentAsString())
                .path("data");
        assertThat(tamperedData.path("failed").asInt()).isEqualTo(1);
        assertThat(tamperedData.path("idempotent").asInt())
                .isEqualTo(manifest.path("packages").size() - 1);

        Map<String, byte[]> noManifest = new HashMap<>(entries);
        noManifest.remove("catalog.json");
        importBundle(admin, DeterministicZip.build(noManifest)).andExpect(status().isBadRequest());
        importBundle(admin, "not a zip".getBytes(StandardCharsets.UTF_8)).andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.ResultActions importBundle(Session session, byte[] bundle)
            throws Exception {
        return mockMvc.perform(multipart("/api/v1/packages/offline-catalog/import")
                .file(new MockMultipartFile("file", "forgex-offline-catalog.zip", "application/zip", bundle))
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf()));
    }

    /** Re-packages the exported provider archive under a new version. */
    private byte[] modifiedProviderArchive(Map<String, byte[]> entries, String version) throws Exception {
        String providerPath = null;
        for (String path : entries.keySet()) {
            if (path.startsWith("packages/provider/org.forgex.auth.sa-token/")) {
                providerPath = path;
                break;
            }
        }
        assertThat(providerPath).isNotNull();
        Map<String, byte[]> providerFiles = unzip(entries.get(providerPath));
        String manifest = new String(providerFiles.get("provider.yaml"), StandardCharsets.UTF_8)
                .replace("version: 1.0.0", "version: " + version);
        providerFiles.put("provider.yaml", manifest.getBytes(StandardCharsets.UTF_8));
        return DeterministicZip.build(providerFiles);
    }

    private static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream stream = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    entries.put(entry.getName(), stream.readAllBytes());
                }
            }
        }
        return entries;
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

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-offline-catalog-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

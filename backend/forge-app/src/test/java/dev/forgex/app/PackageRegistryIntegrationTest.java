package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.packages.DeterministicZip;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Sprint 2 package registry flows: safe import, immutability, lifecycle, catalog and audit.
 *
 * <p>The built-in Sa-Token provider (org.forgex.auth.sa-token 1.0.0) is seeded at startup; tests
 * import higher prerelease versions of the same id to exercise the lifecycle.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PackageRegistryIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path EXAMPLE_PROVIDER_DIR = exampleDir();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void builtinPackagesAreSeeded() throws Exception {
        // Version-filtered assertions: lifecycle tests in this class may run before this one.
        mockMvc.perform(get("/api/v1/providers").param("capability", "authentication"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[?(@.id=='org.forgex.auth.sa-token')].version")
                        .value("1.0.0"))
                .andExpect(jsonPath("$.data.items[?(@.id=='org.forgex.auth.sa-token')].lifecycleStatus")
                        .value("ENABLED"))
                .andExpect(jsonPath("$.data.items[?(@.id=='org.forgex.auth.sa-token')].trustLevel")
                        .value("OFFICIAL"));

        MvcResult templates = mockMvc.perform(get("/api/v1/templates"))
                .andExpect(status().isOk())
                .andReturn();
        com.fasterxml.jackson.databind.JsonNode templateItems = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(templates.getResponse().getContentAsString())
                .path("data")
                .path("items");
        // Nine official templates are seeded; ordering within the same second is by id, so match by id.
        org.assertj.core.api.Assertions.assertThat(templateItems)
                .extracting(item -> item.path("id").asText())
                .containsExactlyInAnyOrder(
                        "org.forgex.template.spring-boot-web",
                        "org.forgex.template.java-basic",
                        "org.forgex.template.kotlin-gradle-service",
                        "org.forgex.template.node-ts-service",
                        "org.forgex.template.python-pytest-service",
                        "org.forgex.template.go-http-service",
                        "org.forgex.template.node-ts-event-service",
                        "org.forgex.template.web-typescript-app",
                        "org.forgex.template.dotnet-web-api");
        for (com.fasterxml.jackson.databind.JsonNode item : templateItems) {
            org.assertj.core.api.Assertions.assertThat(
                            item.path("lifecycleStatus").asText())
                    .isEqualTo("ENABLED");
        }

        mockMvc.perform(get("/api/v1/providers").param("category", "authorization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void importInstallsVersionDisabledAndUntrusted() throws Exception {
        String version = "9.9.0-imported.1";

        MvcResult result = importProvider(providerArchive(version), version)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.packageType").value("provider"))
                .andExpect(jsonPath("$.data.id").value("org.forgex.auth.sa-token"))
                .andExpect(jsonPath("$.data.version").value(version))
                .andExpect(jsonPath("$.data.validationStatus").value("VALID"))
                .andExpect(jsonPath("$.data.lifecycleStatus").value("DISABLED"))
                .andExpect(jsonPath("$.data.trustLevel").value("UNTRUSTED"))
                .andExpect(jsonPath("$.data.fileCount").isNumber())
                .andExpect(jsonPath("$.data.archiveSha256").isString())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        String instanceId = body.get("data").get("instanceId").asText();
        assertThat(instanceId).matches("^[0-9A-HJKMNP-TV-Z]{26}$");

        mockMvc.perform(get("/api/v1/providers/org.forgex.auth.sa-token/versions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[?(@.version=='" + version + "')].lifecycleStatus")
                        .value("DISABLED"));
    }

    @Test
    void identicalReimportIsIdempotent() throws Exception {
        String version = "9.9.1-idem.1";
        byte[] archive = providerArchive(version);

        MvcResult first =
                importProvider(archive, version).andExpect(status().isCreated()).andReturn();
        String firstInstance = objectMapper
                .readTree(first.getResponse().getContentAsString())
                .get("data")
                .get("instanceId")
                .asText();

        MvcResult second =
                importProvider(archive, version).andExpect(status().isCreated()).andReturn();
        JsonNode body = objectMapper.readTree(second.getResponse().getContentAsString());

        assertThat(body.get("data").get("instanceId").asText()).isEqualTo(firstInstance);
        assertThat(body.get("data").get("idempotent").asBoolean()).isTrue();
    }

    @Test
    void sameVersionWithDifferentContentIsRejected() throws Exception {
        String version = "9.9.2-immutable.1";
        importProvider(providerArchive(version), version).andExpect(status().isCreated());

        // Same (id, version) but the manifest features differ: canonical manifest changes.
        String manifest = providerManifest(version).replace("token-validation", "token-validation-real");
        Map<String, byte[]> files = exampleProviderFiles();
        files.put("provider.yaml", manifest.getBytes(StandardCharsets.UTF_8));

        importProvider(DeterministicZip.build(files), version)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PACKAGE_VERSION_IMMUTABLE"));
    }

    @Test
    void invalidManifestIsRejectedWithDiagnostics() throws Exception {
        String manifest = providerManifest("9.9.3-invalid.1").replace("schemaVersion: \"1\"\n", "");
        Map<String, byte[]> files = exampleProviderFiles();
        files.put("provider.yaml", manifest.getBytes(StandardCharsets.UTF_8));
        byte[] archive = DeterministicZip.build(files);

        mockMvc.perform(multipart("/api/v1/packages/providers/import")
                        .file(new MockMultipartFile("file", "provider.zip", "application/zip", archive)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PACKAGE_INVALID"))
                .andExpect(jsonPath("$.data[0].code").value("MANIFEST_SCHEMA_INVALID"));
    }

    @Test
    void traversalEntryIsRejected() throws Exception {
        Map<String, byte[]> files = new HashMap<>(exampleProviderFiles());
        files.put("../escape.txt", "nope".getBytes(StandardCharsets.UTF_8));
        byte[] archive = rawZip(files);

        mockMvc.perform(multipart("/api/v1/packages/providers/import")
                        .file(new MockMultipartFile("file", "evil.zip", "application/zip", archive)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PACKAGE_INVALID"))
                .andExpect(jsonPath("$.data[?(@.code=='UNSAFE_ENTRY_PATH')]").isNotEmpty());
    }

    @Test
    void nonZipUploadIsUnsupportedMediaType() throws Exception {
        MockMultipartFile file =
                new MockMultipartFile("file", "provider.txt", "text/plain", "definitely not a zip".getBytes());

        mockMvc.perform(multipart("/api/v1/packages/providers/import").file(file))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void emptyUploadIsRejected() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "provider.zip", "application/zip", new byte[0]);

        mockMvc.perform(multipart("/api/v1/packages/providers/import").file(file))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void enableRollbackDeleteLifecycleWorks() throws Exception {
        String version = "9.9.4-lifecycle.1";
        importProvider(providerArchive(version), version).andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/packages/provider/org.forgex.auth.sa-token/enable")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"" + version + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lifecycleStatus").value("ENABLED"))
                .andExpect(jsonPath("$.data.trustLevel").value("USER_APPROVED"));

        mockMvc.perform(get("/api/v1/providers/org.forgex.auth.sa-token/versions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[?(@.version=='1.0.0')].lifecycleStatus")
                        .value("DISABLED"));

        // Deleting an enabled version is a conflict.
        mockMvc.perform(delete("/api/v1/packages/provider/org.forgex.auth.sa-token")
                        .param("version", version))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Roll back to the official version; the imported version is disabled automatically.
        mockMvc.perform(post("/api/v1/packages/provider/org.forgex.auth.sa-token/rollback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"1.0.0\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value("1.0.0"))
                .andExpect(jsonPath("$.data.trustLevel").value("OFFICIAL"));

        mockMvc.perform(delete("/api/v1/packages/provider/org.forgex.auth.sa-token")
                        .param("version", version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"));

        mockMvc.perform(get("/api/v1/providers/org.forgex.auth.sa-token/versions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[?(@.version=='" + version + "')]")
                        .isEmpty());
    }

    @Test
    void revalidateReturnsValidReport() throws Exception {
        String version = "9.9.5-revalidate.1";
        importProvider(providerArchive(version), version).andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/packages/provider/org.forgex.auth.sa-token/validate")
                        .param("version", version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.validationStatus").value("VALID"));
    }

    @Test
    void auditEventsRecordImportsAndLifecycle() throws Exception {
        String version = "9.9.6-audit.1";
        importProvider(providerArchive(version), version).andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/packages/provider/org.forgex.auth.sa-token/enable")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"" + version + "\"}"))
                .andExpect(status().isOk());

        Integer imports = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_type = 'package.import'", Integer.class);
        Integer enables = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_type = 'package.enable'", Integer.class);
        assertThat(imports).isGreaterThanOrEqualTo(1);
        assertThat(enables).isGreaterThanOrEqualTo(1);
    }

    private ResultActions importProvider(byte[] archive, String version) throws Exception {
        return mockMvc.perform(multipart("/api/v1/packages/providers/import")
                .file(new MockMultipartFile("file", "provider-" + version + ".zip", "application/zip", archive)));
    }

    private static byte[] providerArchive(String version) {
        Map<String, byte[]> files = exampleProviderFiles();
        files.put("provider.yaml", providerManifest(version).getBytes(StandardCharsets.UTF_8));
        return DeterministicZip.build(files);
    }

    private static Map<String, byte[]> exampleProviderFiles() {
        Map<String, byte[]> files = new HashMap<>();
        try (Stream<Path> paths = Files.walk(EXAMPLE_PROVIDER_DIR)) {
            paths.filter(Files::isRegularFile).forEach(path -> {
                try {
                    String relative =
                            EXAMPLE_PROVIDER_DIR.relativize(path).toString().replace('\\', '/');
                    files.put(relative, Files.readAllBytes(path));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        files.remove("provider.yaml");
        return files;
    }

    private static String providerManifest(String version) {
        try {
            String original = Files.readString(EXAMPLE_PROVIDER_DIR.resolve("provider.yaml"));
            return original.replace("version: 1.0.0", "version: " + version);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Builds an archive without trusted-builder path normalization, for hostile fixtures. */
    private static byte[] rawZip(Map<String, byte[]> files) throws IOException {
        var output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    @Test
    void catalogSummaryReflectsEnabledVersionAndPendingUpdates() throws Exception {
        String first = "9.9.6-update.1";
        String second = "9.9.7-update.1";
        String id = "org.forgex.auth.sa-token";

        importProvider(providerArchive(first), first).andExpect(status().isCreated());
        enable(id, first);

        // The summary reflects the version in effect (the enabled one), not the newest one.
        mockMvc.perform(get("/api/v1/providers").param("capability", "authentication"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[?(@.id=='" + id + "')].version").value(first))
                .andExpect(jsonPath("$.data.items[?(@.id=='" + id + "')].lifecycleStatus")
                        .value("ENABLED"))
                .andExpect(jsonPath("$.data.items[?(@.id=='" + id + "')].installedVersions")
                        .value(2))
                .andExpect(jsonPath("$.data.items[?(@.id=='" + id + "')].updateAvailable")
                        .value(false));

        // Importing a newer version keeps the summary on the enabled version and flags the update.
        importProvider(providerArchive(second), second).andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/providers").param("capability", "authentication"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[?(@.id=='" + id + "')].version").value(first))
                .andExpect(jsonPath("$.data.items[?(@.id=='" + id + "')].installedVersions")
                        .value(3))
                .andExpect(jsonPath("$.data.items[?(@.id=='" + id + "')].updateAvailable")
                        .value(true));

        // Rolling back to the official version: the newer valid versions still count as updates.
        mockMvc.perform(post("/api/v1/packages/provider/" + id + "/rollback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"1.0.0\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/providers").param("capability", "authentication"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[?(@.id=='" + id + "')].version").value("1.0.0"))
                .andExpect(jsonPath("$.data.items[?(@.id=='" + id + "')].trustLevel")
                        .value("OFFICIAL"))
                .andExpect(jsonPath("$.data.items[?(@.id=='" + id + "')].updateAvailable")
                        .value(true));

        // Clean up the imported versions so later assertions see the seeded state.
        mockMvc.perform(delete("/api/v1/packages/provider/" + id).param("version", first))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/packages/provider/" + id).param("version", second))
                .andExpect(status().isOk());
    }

    private void enable(String packageId, String version) throws Exception {
        mockMvc.perform(post("/api/v1/packages/provider/" + packageId + "/enable")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"" + version + "\"}"))
                .andExpect(status().isOk());
    }

    private static Path exampleDir() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "packages", "providers", "sa-token")
                .toAbsolutePath()
                .normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-packages-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}

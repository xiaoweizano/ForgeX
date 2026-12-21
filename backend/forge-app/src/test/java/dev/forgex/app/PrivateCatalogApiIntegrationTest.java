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
 * V2.0 private catalogs: member submissions stay private to the submitter (and administrators),
 * members see their own private catalog, and approval publishes the version to the shared
 * organization catalog.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PrivateCatalogApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "catalog-admin-pw";
    private static final String PASSWORD = "catalog-member-pw";
    private static final String PROVIDER_ID = "org.forgex.auth.sa-token";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "catalog-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void memberSubmissionsStayPrivateUntilAnAdministratorApprovesThem() throws Exception {
        Session admin = login("catalog-admin", ADMIN_PASSWORD);
        createMember(admin, "catalog-alice");
        createMember(admin, "catalog-bob");
        Session alice = login("catalog-alice", PASSWORD);
        Session bob = login("catalog-bob", PASSWORD);

        String published = "9.8.2-catalog.1";
        String withdrawn = "9.8.2-catalog.2";

        // A member submission enters the submitter's private catalog.
        mockMvc.perform(multipart("/api/v1/packages/providers/import")
                        .file(new MockMultipartFile(
                                "file", "sa-token.zip", "application/zip", providerArchive(published)))
                        .cookie(alice.cookie())
                        .header("X-CSRF-Token", alice.csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.version").value(published))
                .andExpect(jsonPath("$.data.lifecycleStatus").value("DISABLED"))
                .andExpect(jsonPath("$.data.trustLevel").value("UNTRUSTED"))
                .andExpect(jsonPath("$.data.visibility").value("PRIVATE"));
        mockMvc.perform(multipart("/api/v1/packages/providers/import")
                        .file(new MockMultipartFile(
                                "file", "sa-token.zip", "application/zip", providerArchive(withdrawn)))
                        .cookie(alice.cookie())
                        .header("X-CSRF-Token", alice.csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.visibility").value("PRIVATE"));

        // The submitter sees the private versions, another member does not, administrators see all.
        assertThat(versions(alice, PROVIDER_ID, published)).isEqualTo("PRIVATE");
        assertThat(versions(bob, PROVIDER_ID, published)).isNull();
        assertThat(versions(admin, PROVIDER_ID, published)).isEqualTo("PRIVATE");

        // The private catalog lists only the caller's submissions.
        JsonNode aliceSubmissions = submissions(alice);
        assertThat(aliceSubmissions).hasSize(2);
        assertThat(aliceSubmissions.get(0).path("reviewState").asText()).isEqualTo("PENDING_REVIEW");
        assertThat(aliceSubmissions.get(0).path("visibility").asText()).isEqualTo("PRIVATE");
        assertThat(submissions(bob)).isEmpty();
        assertThat(submissions(admin)).hasSize(2);

        // The review queue shows both the submitter and the private visibility.
        MvcResult pending = mockMvc.perform(
                        get("/api/v1/packages/review/pending").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        String pendingJson = pending.getResponse().getContentAsString();
        assertThat(pendingJson).contains(published).contains("catalog-alice").contains("PRIVATE");

        // Another member cannot withdraw someone else's submission.
        mockMvc.perform(post("/api/v1/packages/submissions/withdraw")
                        .cookie(bob.cookie())
                        .header("X-CSRF-Token", bob.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withdrawBody(published)))
                .andExpect(status().isNotFound());

        // The submitter withdraws their own pending submission (logical tombstone).
        mockMvc.perform(post("/api/v1/packages/submissions/withdraw")
                        .cookie(alice.cookie())
                        .header("X-CSRF-Token", alice.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withdrawBody(withdrawn)))
                .andExpect(status().isOk());
        assertThat(submissions(alice)).hasSize(1);
        assertThat(versions(alice, PROVIDER_ID, withdrawn)).isNull();

        // Approval publishes the private version into the shared organization catalog.
        mockMvc.perform(post("/api/v1/packages/review/approve")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody("provider", PROVIDER_ID, published)))
                .andExpect(status().isOk());
        assertThat(versions(bob, PROVIDER_ID, published)).isEqualTo("SHARED");
        assertThat(submissions(alice)).isEmpty();

        // Published versions cannot be withdrawn by the submitter any more.
        mockMvc.perform(post("/api/v1/packages/submissions/withdraw")
                        .cookie(alice.cookie())
                        .header("X-CSRF-Token", alice.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withdrawBody(published)))
                .andExpect(status().isNotFound());
    }

    private void createMember(Session admin, String username) throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", PASSWORD, "role", "MEMBER"))))
                .andExpect(status().isCreated());
    }

    private String versions(Session session, String providerId, String version) throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/v1/providers/" + providerId + "/versions").cookie(session.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        for (JsonNode item : objectMapper.readTree(body).path("data").path("items")) {
            if (version.equals(item.path("version").asText())) {
                return item.path("visibility").asText();
            }
        }
        return null;
    }

    private JsonNode submissions(Session session) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/packages/submissions").cookie(session.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private String withdrawBody(String version) throws Exception {
        return objectMapper.writeValueAsString(Map.of("type", "provider", "id", PROVIDER_ID, "version", version));
    }

    private static String reviewBody(String type, String id, String version) throws Exception {
        return new ObjectMapper().writeValueAsString(Map.of("type", type, "id", id, "version", version));
    }

    private byte[] providerArchive(String version) throws IOException {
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
        files.put("provider.yaml", manifest.getBytes(StandardCharsets.UTF_8));
        return DeterministicZip.build(files);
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
            Path root = Files.createTempDirectory("forgex-catalog-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

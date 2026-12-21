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
 * V2.0 package publishing review: members submit packages (import arrives DISABLED + UNTRUSTED),
 * administrators list the pending versions and approve (enable) or reject (tombstone); members
 * cannot review or enable.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PackageReviewApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "review-admin-pw";
    private static final String MEMBER_PASSWORD = "review-member-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "review-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void memberSubmissionsWaitForAdministratorReview() throws Exception {
        Session admin = login("review-admin", ADMIN_PASSWORD);
        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "review-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated())
                .andReturn();
        String memberId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();
        Session member = login("review-member", MEMBER_PASSWORD);

        // A member may submit a package; it arrives DISABLED + UNTRUSTED.
        String approveVersion = "9.8.1-review.1";
        MvcResult submitted = mockMvc.perform(multipart("/api/v1/packages/providers/import")
                        .file(new MockMultipartFile(
                                "file", "sa-token.zip", "application/zip", providerArchive(approveVersion)))
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.version").value(approveVersion))
                .andExpect(jsonPath("$.data.lifecycleStatus").value("DISABLED"))
                .andExpect(jsonPath("$.data.trustLevel").value("UNTRUSTED"))
                .andReturn();
        assertThat(objectMapper
                        .readTree(submitted.getResponse().getContentAsString())
                        .path("data")
                        .path("id")
                        .asText())
                .isEqualTo("org.forgex.auth.sa-token");

        // The pending list is administrator-only and contains the submission with its submitter.
        mockMvc.perform(get("/api/v1/packages/review/pending").cookie(member.cookie()))
                .andExpect(status().isForbidden());
        MvcResult pending = mockMvc.perform(
                        get("/api/v1/packages/review/pending").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode pendingItems = objectMapper
                .readTree(pending.getResponse().getContentAsString())
                .path("data");
        assertThat(pendingItems.toString()).contains(approveVersion).contains("review-member");

        // Members cannot approve, reject or enable.
        mockMvc.perform(post("/api/v1/packages/review/approve")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody("provider", "org.forgex.auth.sa-token", approveVersion)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/packages/provider/org.forgex.auth.sa-token/enable")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"" + approveVersion + "\"}"))
                .andExpect(status().isForbidden());

        // The administrator approves: the version becomes ENABLED (the built-in 1.0.0 is disabled).
        mockMvc.perform(post("/api/v1/packages/review/approve")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody("provider", "org.forgex.auth.sa-token", approveVersion)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lifecycleStatus").value("ENABLED"))
                .andExpect(jsonPath("$.data.trustLevel").value("USER_APPROVED"));
        mockMvc.perform(get("/api/v1/packages/review/pending").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.version=='" + approveVersion + "')]")
                        .isEmpty());

        // A second submission can be rejected: tombstoned, no longer installed.
        String rejectVersion = "9.8.2-review.1";
        mockMvc.perform(multipart("/api/v1/packages/providers/import")
                        .file(new MockMultipartFile(
                                "file", "sa-token.zip", "application/zip", providerArchive(rejectVersion)))
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/packages/review/reject")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody("provider", "org.forgex.auth.sa-token", rejectVersion)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/packages/review/pending").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.version=='" + rejectVersion + "')]")
                        .isEmpty());
        mockMvc.perform(get("/api/v1/providers/org.forgex.auth.sa-token/versions")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[?(@.version=='" + rejectVersion + "')]")
                        .isEmpty());

        // Approving something not pending conflicts (the enabled version is no longer pending).
        mockMvc.perform(post("/api/v1/packages/review/approve")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody("provider", "org.forgex.auth.sa-token", approveVersion)))
                .andExpect(status().isConflict());

        // Restore the built-in state and disable the test member.
        mockMvc.perform(post("/api/v1/packages/provider/org.forgex.auth.sa-token/rollback")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"1.0.0\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                "/api/v1/users/" + memberId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());
    }

    private static String reviewBody(String type, String id, String version) throws Exception {
        return new ObjectMapper().writeValueAsString(Map.of("type", type, "id", id, "version", version));
    }

    private byte[] providerArchive(String version) throws IOException {
        Path example = Paths.get(System.getProperty("forgex.repo.root", "../.."))
                .toAbsolutePath()
                .normalize()
                .resolve("examples/packages/providers/sa-token");
        Map<String, byte[]> files = new java.util.HashMap<>();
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
            Path root = Files.createTempDirectory("forgex-review-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

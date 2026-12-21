package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * V2.0 team generation history: every job records the requesting account, members see the whole
 * team's history and can filter it to a single member.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TeamGenerationHistoryApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();
    private static final String ADMIN_PASSWORD = "history-admin-pw";
    private static final String MEMBER_PASSWORD = "history-member-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "history-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void jobsRecordTheRequesterAndTheHistoryFiltersByMember() throws Exception {
        Session admin = login("history-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "history-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("history-member", MEMBER_PASSWORD);

        generate(member, "demo-member");
        generate(admin, "demo-admin");

        // The team-wide history attributes each job to its requester.
        JsonNode items = listJobs(member, null);
        Map<String, String> requestedBy = new HashMap<>();
        for (JsonNode item : items) {
            requestedBy.put(
                    item.path("project").path("artifactId").asText(),
                    item.path("requestedBy").asText());
        }
        assertThat(requestedBy)
                .containsEntry("demo-member", "history-member")
                .containsEntry("demo-admin", "history-admin");

        // Any member may narrow the history to one account.
        JsonNode memberOnly = listJobs(member, "history-member");
        assertThat(memberOnly).hasSize(1);
        assertThat(memberOnly.get(0).path("project").path("artifactId").asText())
                .isEqualTo("demo-member");
        assertThat(memberOnly.get(0).path("requestedBy").asText()).isEqualTo("history-member");

        JsonNode adminOnly = listJobs(admin, "history-admin");
        assertThat(adminOnly).hasSize(1);
        assertThat(adminOnly.get(0).path("project").path("artifactId").asText()).isEqualTo("demo-admin");

        // Unknown accounts match nothing; blank actor is treated as no filter.
        assertThat(listJobs(member, "no-such-member")).isEmpty();
        assertThat(listJobs(member, "  ")).hasSize(2);
    }

    private void generate(Session session, String artifactId) throws Exception {
        mockMvc.perform(post("/api/v1/generations")
                        .cookie(session.cookie())
                        .header("X-CSRF-Token", session.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(artifactId)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.requestedBy").value(session.username()));
    }

    private JsonNode listJobs(Session session, String actor) throws Exception {
        var request = get("/api/v1/generations").cookie(session.cookie());
        if (actor != null) {
            request.param("actor", actor);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return objectMapper
                .readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("items");
    }

    private String requestBody(String artifactId) throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = yaml.load(Files.readString(FIXTURE));
        @SuppressWarnings("unchecked")
        Map<String, Object> project = (Map<String, Object>) spec.get("project");
        project.put("artifactId", artifactId);
        Map<String, Object> body = new HashMap<>();
        body.put("spec", spec);
        body.put("acknowledgedWarnings", java.util.List.of("CAPABILITY_FEATURE_GAP"));
        return objectMapper.writeValueAsString(body);
    }

    private Session login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new Session(
                username,
                result.getResponse().getCookie("FORGEX_SESSION"),
                body.path("data").path("csrfToken").asText());
    }

    private record Session(String username, Cookie cookie, String csrf) {}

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
            Path root = Files.createTempDirectory("forgex-team-history-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

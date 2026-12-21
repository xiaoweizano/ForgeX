package dev.forgex.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import javax.sql.DataSource;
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
 * V2.1 audit retention: administrators configure the retention window and purge old events; the
 * policy and the purge action stay administrator-only and audited.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditRetentionApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "retention-admin-pw";
    private static final String MEMBER_PASSWORD = "retention-member-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    DataSource dataSource;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "retention-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void administratorsConfigureRetentionAndPurgeEventsOlderThanTheWindow() throws Exception {
        Session admin = login("retention-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "retention-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("retention-member", MEMBER_PASSWORD);

        // The default keeps audit events forever; members may read the policy.
        mockMvc.perform(get("/api/v1/settings/audit-retention").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.retentionDays").doesNotExist());

        // Members cannot change the window or trigger a purge.
        mockMvc.perform(put("/api/v1/settings/audit-retention")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"retentionDays\":30}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/settings/audit-retention/run")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isForbidden());

        // Administrators set a 30-day window.
        putRetention(admin, "{\"retentionDays\":30}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.retentionDays").value(30));
        mockMvc.perform(get("/api/v1/settings/audit-retention").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.retentionDays").value(30));

        // Out-of-range windows are rejected.
        putRetention(admin, "{\"retentionDays\":0}").andExpect(status().isBadRequest());
        putRetention(admin, "{\"retentionDays\":9999}").andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/settings/audit-retention")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        // Seed an audit event older than the window, then purge.
        insertOldAuditEvent("test.old.event", Instant.now().minus(Duration.ofDays(40)));
        mockMvc.perform(post("/api/v1/settings/audit-retention/run")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.retentionDays").value(30))
                .andExpect(jsonPath("$.data.deleted").value(1))
                .andExpect(jsonPath("$.data.cutoff").isNotEmpty());
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "test.old.event"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(0));

        // The configuration change and the purge run are both audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "settings.audit-retention"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.audit-retention"));
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "audit.retention.purge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("audit.retention.purge"));

        // Clearing the window returns to keep-forever; a purge then deletes nothing.
        putRetention(admin, "{\"retentionDays\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.retentionDays").doesNotExist());
        mockMvc.perform(post("/api/v1/settings/audit-retention/run")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(false))
                .andExpect(jsonPath("$.data.deleted").value(0));
    }

    private org.springframework.test.web.servlet.ResultActions putRetention(Session session, String body)
            throws Exception {
        return mockMvc.perform(put("/api/v1/settings/audit-retention")
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void insertOldAuditEvent(String eventType, Instant occurredAt) throws Exception {
        String sql = "INSERT INTO audit_event (id, event_type, actor, subject_type, subject_id, details_json,"
                + " trace_id, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, "01OLDAUDIT00000000000000001");
            statement.setString(2, eventType);
            statement.setString(3, "system");
            statement.setString(4, "test");
            statement.setString(5, "seed");
            statement.setString(6, "{}");
            statement.setString(7, "seed-trace");
            statement.setString(8, occurredAt.toString());
            statement.executeUpdate();
        }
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
            Path root = Files.createTempDirectory("forgex-audit-retention-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

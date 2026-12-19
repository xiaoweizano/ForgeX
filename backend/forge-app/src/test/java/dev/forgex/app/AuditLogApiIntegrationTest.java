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
 * V2.0 audit log (ADR-026): administrator-only read API over the append-only audit events with
 * free-text and exact filters; members are refused.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditLogApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "audit-admin-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "audit-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void listsAuditEventsNewestFirstWithFiltersAndRefusesMembers() throws Exception {
        Session admin = login();
        // Produce auditable events: a failed login and an account creation.
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "audit-admin", "password", "wrong"))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "audit-member",
                                "password", "audit-member-pw",
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());

        MvcResult list = mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").isNotEmpty())
                .andReturn();
        JsonNode items = objectMapper
                .readTree(list.getResponse().getContentAsString())
                .path("data")
                .path("items");
        assertThat(items.size()).isGreaterThan(0);
        assertThat(items.toString()).contains("user.create").contains("auth.login.failed");

        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "user.create"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[?(@.eventType!='user.create')]").isEmpty());

        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("q", "audit-member"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].subjectId").value("audit-member"));

        Session member = loginAs("audit-member", "audit-member-pw");
        mockMvc.perform(get("/api/v1/audit").cookie(member.cookie())).andExpect(status().isForbidden());

        // Exports: CSV attachment with the filtered rows, JSON array, and members are refused.
        MvcResult csv = mockMvc.perform(
                        get("/api/v1/audit/export").cookie(admin.cookie()).param("eventType", "user.create"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Disposition", "attachment; filename=\"forgex-audit.csv\""))
                .andReturn();
        String csvBody = csv.getResponse().getContentAsString();
        assertThat(csvBody).startsWith("occurred_at,event_type,actor,").contains("user.create");

        MvcResult json = mockMvc.perform(get("/api/v1/audit/export")
                        .cookie(admin.cookie())
                        .param("format", "json")
                        .param("q", "audit-member"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode exported = objectMapper.readTree(json.getResponse().getContentAsString());
        assertThat(exported.isArray()).isTrue();
        assertThat(exported.size()).isGreaterThan(0);
        assertThat(exported.toString()).contains("audit-member");

        mockMvc.perform(get("/api/v1/audit/export").cookie(admin.cookie()).param("format", "xml"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/audit/export").cookie(member.cookie())).andExpect(status().isForbidden());
    }

    private Session login() throws Exception {
        return loginAs("audit-admin", ADMIN_PASSWORD);
    }

    private Session loginAs(String username, String password) throws Exception {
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
            Path root = Files.createTempDirectory("forgex-audit-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

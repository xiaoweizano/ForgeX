package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
 * V2.0 account administration (ADR-026): bootstrap from the legacy configuration, administrator-
 * only user management, disabled accounts losing access immediately and the last-administrator
 * guard.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserManagementApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "bootstrap-admin-pw";
    private static final String MEMBER_PASSWORD = "member-password-1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "bootstrap-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void bootstrappedAdminManagesAccountsAndDisabledUsersLoseAccess() throws Exception {
        Session admin = login("bootstrap-admin", ADMIN_PASSWORD);

        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "member-one",
                                "password", MEMBER_PASSWORD,
                                "displayName", "Member One",
                                "role", "MEMBER"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.username").value("member-one"))
                .andExpect(jsonPath("$.data.role").value("MEMBER"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andReturn();
        String memberId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();

        // The member can sign in but cannot administer accounts.
        Session member = login("member-one", MEMBER_PASSWORD);
        mockMvc.perform(get("/api/v1/users").cookie(member.cookie())).andExpect(status().isForbidden());

        // Disabling the member ends their session and blocks new logins.
        mockMvc.perform(put("/api/v1/users/" + memberId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"));

        mockMvc.perform(get("/api/v1/settings").cookie(member.cookie())).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "member-one", "password", MEMBER_PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("This account is disabled."));

        // The last active administrator cannot be demoted or disabled.
        MvcResult list = mockMvc.perform(get("/api/v1/users").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode users =
                objectMapper.readTree(list.getResponse().getContentAsString()).path("data");
        String adminId = null;
        for (JsonNode user : users) {
            if ("bootstrap-admin".equals(user.path("username").asText())) {
                adminId = user.path("id").asText();
            }
        }
        assertThat(adminId).isNotNull();
        mockMvc.perform(put("/api/v1/users/" + adminId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MEMBER\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void memberRoleIsEnforcedAcrossTheAdministratorSurfaceAndProfileOwnership() throws Exception {
        Session admin = login("bootstrap-admin", ADMIN_PASSWORD);

        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "member-two",
                                "password", MEMBER_PASSWORD,
                                "displayName", "Member Two",
                                "role", "MEMBER"))))
                .andExpect(status().isCreated())
                .andReturn();
        String memberId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();
        Session member = login("member-two", MEMBER_PASSWORD);

        // Members submit packages for review but cannot perform lifecycle actions or settings writes
        // (V2.0 publishing workflow: submission is allowed, enabling is the administrator's call).
        mockMvc.perform(post("/api/v1/packages/provider/org.forgex.auth.sa-token/enable")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":\"1.0.0\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/packages/review/approve")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"provider\",\"id\":\"x\",\"version\":\"1.0.0\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/settings")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        // Reading the catalog and settings stays open to members.
        mockMvc.perform(get("/api/v1/settings").cookie(member.cookie())).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/templates").cookie(member.cookie())).andExpect(status().isOk());

        // Profiles are owned: the member sees only their own; the admin sees both.
        String adminProfileId = createProfile(admin, "admin-draft-" + System.nanoTime());
        String memberProfileId = createProfile(member, "member-draft-" + System.nanoTime());
        MvcResult memberList = mockMvc.perform(get("/api/v1/projects").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode memberItems = objectMapper
                .readTree(memberList.getResponse().getContentAsString())
                .path("data")
                .path("items");
        org.assertj.core.api.Assertions.assertThat(memberItems)
                .allSatisfy(item -> org.assertj.core.api.Assertions.assertThat(
                                item.path("name").asText())
                        .doesNotContain("admin-draft"));
        org.assertj.core.api.Assertions.assertThat(memberItems)
                .anySatisfy(item -> org.assertj.core.api.Assertions.assertThat(
                                item.path("id").asText())
                        .isEqualTo(memberProfileId));
        // Fetching someone else's profile is a 404 for the member, 200 for the admin.
        mockMvc.perform(get("/api/v1/projects/" + adminProfileId).cookie(member.cookie()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/projects/" + memberProfileId).cookie(admin.cookie()))
                .andExpect(status().isOk());

        // Restore the member so later runs start from a clean state.
        mockMvc.perform(put("/api/v1/users/" + memberId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());
    }

    private String createProfile(Session session, String name) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/projects")
                        .cookie(session.cookie())
                        .header("X-CSRF-Token", session.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("name", name, "spec", objectMapper.readTree(specJson())))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();
    }

    private static String specJson() {
        return "{\"schemaVersion\":\"1\","
                + "\"template\":{\"id\":\"org.forgex.template.spring-boot-web\",\"versionRange\":\"1.0.0\"},"
                + "\"project\":{\"groupId\":\"com.acme\",\"artifactId\":\"role-test\",\"name\":\"Role Test\","
                + "\"packageName\":\"com.acme.roletest\",\"version\":\"0.1.0\",\"javaVersion\":\"21\"},"
                + "\"build\":{\"system\":\"maven\"},\"capabilities\":[]}";
    }

    @Test
    void sharedProfilesAreVisibleToMembersButOnlyTheOwnerCanEditOrDelete() throws Exception {
        Session admin = login("bootstrap-admin", ADMIN_PASSWORD);
        String suffix = Long.toHexString(System.nanoTime());
        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "share-" + suffix, "password", MEMBER_PASSWORD, "role", "MEMBER"))))
                .andExpect(status().isCreated())
                .andReturn();
        String memberId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();
        Session member = login("share-" + suffix, MEMBER_PASSWORD);

        // The admin shares a profile; the member sees it and can read it but not edit or delete it.
        String sharedName = "shared-template-" + suffix;
        String sharedId = createProfile(admin, sharedName);
        mockMvc.perform(post("/api/v1/projects/" + sharedId + "/share")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shared\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shared").value(true));

        mockMvc.perform(get("/api/v1/projects/" + sharedId).cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shared").value(true));
        MvcResult memberList = mockMvc.perform(get("/api/v1/projects").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper
                .readTree(memberList.getResponse().getContentAsString())
                .path("data")
                .path("items");
        org.assertj.core.api.Assertions.assertThat(items.toString()).contains(sharedName);

        mockMvc.perform(delete("/api/v1/projects/" + sharedId)
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isNotFound());

        // The member clones the shared profile into their own draft.
        MvcResult cloned = mockMvc.perform(post("/api/v1/projects/" + sharedId + "/clone")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value(sharedName + " (copy)"))
                .andExpect(jsonPath("$.data.shared").value(false))
                .andReturn();
        String cloneId = objectMapper
                .readTree(cloned.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();

        // The clone belongs to the member: they can delete it; the admin can still see the original.
        mockMvc.perform(delete("/api/v1/projects/" + cloneId)
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/projects/" + sharedId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(put("/api/v1/users/" + memberId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsInvalidAccountRequests() throws Exception {
        Session admin = login("bootstrap-admin", ADMIN_PASSWORD);

        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "bad", "password", "short", "role", "MEMBER"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "bootstrap-admin",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isConflict());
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
            Path root = Files.createTempDirectory("forgex-users-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

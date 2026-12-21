package dev.forgex.app;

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
 * V2.2 publisher directory: administrators curate publisher profiles; members browse the
 * directory; profiles combine with the signing key registry and package counts.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PublisherProfileApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "publisher-admin-pw";
    private static final String MEMBER_PASSWORD = "publisher-member-pw";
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
        registry.add("forgex.security.admin-username", () -> "publisher-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void administratorsCuratePublisherProfilesAndMembersBrowseTheDirectory() throws Exception {
        Session admin = login("publisher-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "publisher-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("publisher-member", MEMBER_PASSWORD);

        // The directory is readable by members and starts empty for an unsigned catalog.
        mockMvc.perform(get("/api/v1/publishers").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
        mockMvc.perform(get("/api/v1/publishers/" + PUBLISHER_ID).cookie(member.cookie()))
                .andExpect(status().isNotFound());

        // Members cannot curate publisher profiles.
        mockMvc.perform(put("/api/v1/publishers/" + PUBLISHER_ID)
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody()))
                .andExpect(status().isForbidden());

        // An administrator creates a publisher profile.
        mockMvc.perform(put("/api/v1/publishers/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publisherId").value(PUBLISHER_ID))
                .andExpect(jsonPath("$.data.displayName").value("Acme Publishing"))
                .andExpect(jsonPath("$.data.homepage").value("https://acme.example"))
                .andExpect(jsonPath("$.data.updatedBy").value("publisher-admin"));

        mockMvc.perform(get("/api/v1/publishers/" + PUBLISHER_ID).cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.contactEmail").value("team@acme.example"));
        mockMvc.perform(get("/api/v1/publishers").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].publisherId").value(PUBLISHER_ID))
                .andExpect(jsonPath("$.data[0].displayName").value("Acme Publishing"))
                .andExpect(jsonPath("$.data[0].keyRegistered").value(false));

        // Invalid profiles are rejected.
        mockMvc.perform(put("/api/v1/publishers/Bad_Id")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/publishers/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("displayName", "Acme", "homepage", "http://acme.example"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/publishers/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("displayName", "Acme", "contactEmail", "not-an-email"))))
                .andExpect(status().isBadRequest());

        // Every change is audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "publisher.profile.save"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("publisher.profile.save"));

        // Members cannot delete; administrators can, and the directory reflects it.
        mockMvc.perform(delete("/api/v1/publishers/" + PUBLISHER_ID)
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/publishers/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/publishers/" + PUBLISHER_ID).cookie(admin.cookie()))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/publishers/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isNotFound());
    }

    private String profileBody() throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "displayName", "Acme Publishing",
                "description", "Core packages",
                "homepage", "https://acme.example",
                "contactEmail", "team@acme.example"));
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
            Path root = Files.createTempDirectory("forgex-publisher-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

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
import java.util.HashMap;
import java.util.List;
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
 * V2.1 approved technology stacks (golden paths): administrators curate validated stacks; members
 * read and apply them; writes are administrator-only and audited.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GoldenPathApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "stack-admin-pw";
    private static final String MEMBER_PASSWORD = "stack-member-pw";
    private static final String TEMPLATE_ID = "org.forgex.template.spring-boot-web";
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
        registry.add("forgex.security.admin-username", () -> "stack-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void administratorsCurateValidatedStacksAndMembersReadThem() throws Exception {
        Session admin = login("stack-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "stack-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("stack-member", MEMBER_PASSWORD);

        mockMvc.perform(get("/api/v1/stacks").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        // Members cannot curate stacks.
        mockMvc.perform(put("/api/v1/stacks/spring-web-sa-token")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(stackBody(TEMPLATE_ID, PROVIDER_ID, "authentication", "1.x")))
                .andExpect(status().isForbidden());

        // An administrator curates a validated golden path.
        mockMvc.perform(put("/api/v1/stacks/spring-web-sa-token")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(stackBody(TEMPLATE_ID, PROVIDER_ID, "authentication", "1.x")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("spring-web-sa-token"))
                .andExpect(jsonPath("$.data.template.id").value(TEMPLATE_ID))
                .andExpect(jsonPath("$.data.build.system").value("maven"))
                .andExpect(jsonPath("$.data.capabilities[0].provider.id").value(PROVIDER_ID))
                .andExpect(jsonPath("$.data.updatedBy").value("stack-admin"));

        // Members read the curated stack; the detail endpoint serves the full definition.
        mockMvc.perform(get("/api/v1/stacks").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("spring-web-sa-token"))
                .andExpect(jsonPath("$.data[0].name").value("Spring Boot Web + Sa-Token"));
        mockMvc.perform(get("/api/v1/stacks/spring-web-sa-token").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.capabilities[0].configuration.tokenName")
                        .value("forge-token"));
        mockMvc.perform(get("/api/v1/stacks/no-such-stack").cookie(member.cookie()))
                .andExpect(status().isNotFound());

        // Unknown packages/capabilities, mismatched providers and bad ranges are rejected on write.
        putStack(admin, "bad", stackBody("org.example.unknown", PROVIDER_ID, "authentication", "1.x"))
                .andExpect(status().isBadRequest());
        putStack(admin, "bad", stackBody(TEMPLATE_ID, "org.example.unknown", "authentication", "1.x"))
                .andExpect(status().isBadRequest());
        putStack(admin, "bad", stackBody(TEMPLATE_ID, PROVIDER_ID, "no-such-capability", "1.x"))
                .andExpect(status().isBadRequest());
        putStack(admin, "bad", stackBody(TEMPLATE_ID, PROVIDER_ID, "cache", "1.x"))
                .andExpect(status().isBadRequest());
        putStack(admin, "bad", stackBody(TEMPLATE_ID, PROVIDER_ID, "authentication", "[1.0,2.0)"))
                .andExpect(status().isBadRequest());
        putStack(admin, "Bad_Id", stackBody(TEMPLATE_ID, PROVIDER_ID, "authentication", "1.x"))
                .andExpect(status().isBadRequest());

        // Every change is audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "golden-path.save"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("golden-path.save"));

        // Only administrators delete stacks; after deletion the stack is gone.
        mockMvc.perform(delete("/api/v1/stacks/spring-web-sa-token")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/stacks/spring-web-sa-token")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/stacks/spring-web-sa-token").cookie(admin.cookie()))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/stacks/spring-web-sa-token")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isNotFound());
    }

    private org.springframework.test.web.servlet.ResultActions putStack(Session session, String id, String body)
            throws Exception {
        return mockMvc.perform(put("/api/v1/stacks/" + id)
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String stackBody(String templateId, String providerId, String capability, String providerRange)
            throws Exception {
        Map<String, Object> template = new HashMap<>();
        template.put("id", templateId);
        template.put("versionRange", "1.x");
        Map<String, Object> provider = new HashMap<>();
        provider.put("id", providerId);
        provider.put("versionRange", providerRange);
        Map<String, Object> capabilityEntry = new HashMap<>();
        capabilityEntry.put("capability", capability);
        capabilityEntry.put("selection", "primary");
        capabilityEntry.put("provider", provider);
        capabilityEntry.put("configuration", Map.of("tokenName", "forge-token"));
        Map<String, Object> body = new HashMap<>();
        body.put("name", "Spring Boot Web + Sa-Token");
        body.put("description", "Approved baseline");
        body.put("template", template);
        body.put("build", Map.of("system", "maven"));
        body.put("capabilities", List.of(capabilityEntry));
        body.put("parameters", Map.of("serverPort", 8080));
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
            Path root = Files.createTempDirectory("forgex-stacks-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

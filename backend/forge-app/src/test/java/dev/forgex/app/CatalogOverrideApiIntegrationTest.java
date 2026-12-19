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
 * V2.0 organization compatibility baseline: administrators override catalogued artifact versions
 * and the resolver applies the override when building a plan; members cannot change overrides.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CatalogOverrideApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "override-admin-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "override-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void overridesChangeResolvedVersionsAndStayAdminOnly() throws Exception {
        Session admin = login("override-admin", ADMIN_PASSWORD);
        String key = "spring-boot-starter-web";

        mockMvc.perform(get("/api/v1/settings/catalog-overrides").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overrides").value(org.hamcrest.Matchers.anEmptyMap()));

        mockMvc.perform(put("/api/v1/settings/catalog-overrides")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("overrides", Map.of(key, "3.5.99")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overrides['" + key + "']").value("3.5.99"));

        // The resolver applies the override to the plan's dependency version.
        MvcResult resolve = mockMvc.perform(post("/api/v1/generations/resolve")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"spec\":" + specJson() + "}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode outcome = objectMapper
                .readTree(resolve.getResponse().getContentAsString())
                .path("data");
        org.assertj.core.api.Assertions.assertThat(outcome.toString())
                .as("resolved outcome: " + outcome)
                .contains("3.5.99");

        // Unknown keys and malformed versions are rejected.
        mockMvc.perform(put("/api/v1/settings/catalog-overrides")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("overrides", Map.of("not-a-catalog-key", "1.0.0")))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/settings/catalog-overrides")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("overrides", Map.of(key, "[1.0,2.0)")))))
                .andExpect(status().isBadRequest());

        // Members cannot change the organization baseline.
        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "override-member",
                                "password", "override-member-pw",
                                "role", "MEMBER"))))
                .andExpect(status().isCreated())
                .andReturn();
        String memberId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();
        Session member = login("override-member", "override-member-pw");
        mockMvc.perform(put("/api/v1/settings/catalog-overrides")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("overrides", Map.of()))))
                .andExpect(status().isForbidden());

        // Clearing the overrides restores the catalog's own pin.
        mockMvc.perform(put("/api/v1/settings/catalog-overrides")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("overrides", Map.of()))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings/catalog-overrides").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overrides").value(org.hamcrest.Matchers.anEmptyMap()));

        mockMvc.perform(put("/api/v1/users/" + memberId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());
    }

    private static String specJson() {
        return "{\"schemaVersion\":\"1\","
                + "\"template\":{\"id\":\"org.forgex.template.spring-boot-web\",\"versionRange\":\"1.0.0\"},"
                + "\"project\":{\"groupId\":\"com.acme\",\"artifactId\":\"override-test\",\"name\":\"Override Test\","
                + "\"packageName\":\"com.acme.overridetest\",\"version\":\"0.1.0\",\"javaVersion\":\"21\"},"
                + "\"build\":{\"system\":\"maven\"},\"capabilities\":[]}";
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
            Path root = Files.createTempDirectory("forgex-catalog-override-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

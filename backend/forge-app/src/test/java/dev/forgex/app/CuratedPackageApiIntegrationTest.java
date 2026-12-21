package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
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
 * V2.2 curated (featured) packages: administrators mark installed packages as curated; the
 * catalog reports the flag, sorts curated packages first and supports a {@code curated} filter.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CuratedPackageApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "curated-admin-pw";
    private static final String MEMBER_PASSWORD = "curated-member-pw";
    private static final String PROVIDER_ID = "org.forgex.auth.sa-token";
    private static final String TEMPLATE_ID = "org.forgex.template.java-basic";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "curated-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void administratorsCuratePackagesAndTheCatalogPromotesThem() throws Exception {
        Session admin = login("curated-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "curated-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("curated-member", MEMBER_PASSWORD);

        // Nothing curated by default; members may read the list but not change it.
        mockMvc.perform(get("/api/v1/settings/curated-packages").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.providers").isEmpty())
                .andExpect(jsonPath("$.data.templates").isEmpty());
        mockMvc.perform(put("/api/v1/settings/curated-packages")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(curatedBody(List.of(PROVIDER_ID), List.of())))
                .andExpect(status().isForbidden());

        // An administrator curates one provider and one template.
        mockMvc.perform(put("/api/v1/settings/curated-packages")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(curatedBody(List.of(PROVIDER_ID), List.of(TEMPLATE_ID))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.providers[0]").value(PROVIDER_ID))
                .andExpect(jsonPath("$.data.templates[0]").value(TEMPLATE_ID));

        // Invalid or unknown packages are rejected.
        mockMvc.perform(put("/api/v1/settings/curated-packages")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(curatedBody(List.of("org.example.unknown"), List.of())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/settings/curated-packages")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(curatedBody(List.of("Bad Id"), List.of())))
                .andExpect(status().isBadRequest());

        // The catalog carries the curated flag and a curated filter narrows to featured packages.
        mockMvc.perform(get("/api/v1/providers").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(PROVIDER_ID))
                .andExpect(jsonPath("$.data.items[0].curated").value(true));
        mockMvc.perform(get("/api/v1/providers").param("curated", "true").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(PROVIDER_ID));
        mockMvc.perform(get("/api/v1/providers").param("curated", "false").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(0));

        MvcResult templates = mockMvc.perform(get("/api/v1/templates").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode templateItems = objectMapper
                .readTree(templates.getResponse().getContentAsString())
                .path("data")
                .path("items");
        assertThat(templateItems.get(0).path("id").asText()).isEqualTo(TEMPLATE_ID);
        assertThat(templateItems.get(0).path("curated").asBoolean()).isTrue();
        mockMvc.perform(get("/api/v1/templates").param("curated", "true").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));

        // Every change is audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "settings.curated-packages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.curated-packages"));

        // Clearing curation returns the catalog to plain ordering.
        mockMvc.perform(put("/api/v1/settings/curated-packages")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(curatedBody(List.of(), List.of())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.providers").isEmpty());
        mockMvc.perform(get("/api/v1/providers").param("curated", "true").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(0));
    }

    private String curatedBody(List<String> providers, List<String> templates) throws Exception {
        return objectMapper.writeValueAsString(Map.of("providers", providers, "templates", templates));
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
            Path root = Files.createTempDirectory("forgex-curated-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

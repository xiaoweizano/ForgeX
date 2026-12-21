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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * V2.2 private registries (ADR-043), end to end: this test's own ForgeX server acts as the remote
 * registry over a real loopback HTTP connection. An administrator configures the self-referencing
 * registry, members browse its listing through the server-side proxy, pull a package through the
 * normal import pipeline (checksum pinned, audited) and invalid configuration is rejected.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class PrivateRegistryApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "registry-admin-pw";
    private static final String MEMBER_PASSWORD = "registry-member-pw";
    private static final String PROVIDER_ID = "org.forgex.auth.sa-token";
    private static final String TEMPLATE_ID = "org.forgex.template.java-basic";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @LocalServerPort
    int port;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "registry-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void configuresBrowsesAndPullsFromAPrivateRegistry() throws Exception {
        Session admin = login("registry-admin", ADMIN_PASSWORD);
        createMember();
        Session member = login("registry-member", MEMBER_PASSWORD);

        // Configuration is administrator-only; the stored password is never returned.
        mockMvc.perform(put("/api/v1/settings/registries/self")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name",
                                "Self Registry",
                                "baseUrl",
                                "http://127.0.0.1:" + port + "/",
                                "username",
                                "registry-admin",
                                "password",
                                ADMIN_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("self"))
                .andExpect(jsonPath("$.data.baseUrl").value("http://127.0.0.1:" + port))
                .andExpect(jsonPath("$.data.password").doesNotExist());
        mockMvc.perform(put("/api/v1/settings/registries/other")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name",
                                "Other",
                                "baseUrl",
                                "https://packages.example.com",
                                "username",
                                "u",
                                "password",
                                "p"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/settings/registries/insecure")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name",
                                "Insecure",
                                "baseUrl",
                                "http://packages.example.com",
                                "username",
                                "u",
                                "password",
                                "p"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/settings/registries").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].username").value("registry-admin"))
                .andExpect(jsonPath("$.data[0].password").doesNotExist());

        // The serving side lists the enabled shared catalog with archive checksums.
        MvcResult listing = mockMvc.perform(get("/api/v1/registry/packages").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper
                .readTree(listing.getResponse().getContentAsString())
                .path("data");
        String providerSha = null;
        boolean templateListed = false;
        for (JsonNode item : items) {
            if (PROVIDER_ID.equals(item.path("packageId").asText())
                    && "provider".equals(item.path("type").asText())) {
                providerSha = item.path("archiveSha256").asText();
            }
            if (TEMPLATE_ID.equals(item.path("packageId").asText())
                    && "template".equals(item.path("type").asText())) {
                templateListed = true;
            }
        }
        assertThat(providerSha).isNotEmpty();
        assertThat(templateListed).isTrue();

        byte[] archive = mockMvc.perform(get("/api/v1/registry/providers/" + PROVIDER_ID + "/versions/1.0.0/archive")
                        .cookie(member.cookie()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(archive.length).isPositive();
        mockMvc.perform(get("/api/v1/registry/providers/" + PROVIDER_ID + "/versions/9.9.9/archive")
                        .cookie(member.cookie()))
                .andExpect(status().isNotFound());

        // Members browse the remote listing through the server-side proxy (real loopback login).
        mockMvc.perform(get("/api/v1/registries/self/packages").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].packageId").isNotEmpty());

        // Pulling with the pinned checksum goes through the full import pipeline.
        mockMvc.perform(post("/api/v1/registries/self/import")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type",
                                "provider",
                                "packageId",
                                PROVIDER_ID,
                                "version",
                                "1.0.0",
                                "archiveSha256",
                                providerSha))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(PROVIDER_ID));
        mockMvc.perform(post("/api/v1/registries/self/import")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type",
                                "provider",
                                "packageId",
                                PROVIDER_ID,
                                "version",
                                "1.0.0",
                                "archiveSha256",
                                "0000000000000000000000000000000000000000000000000000000000000000"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/registries/missing/import")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("type", "provider", "packageId", PROVIDER_ID, "version", "1.0.0"))))
                .andExpect(status().isNotFound());

        // Configuration and imports are audited; deleting the registry is administrator-only.
        mockMvc.perform(get("/api/v1/audit")
                        .param("eventType", "registry.package.import")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));
        mockMvc.perform(delete("/api/v1/settings/registries/self")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/settings/registries/self")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings/registries").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(get("/api/v1/audit")
                        .param("eventType", "settings.registries")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));
    }

    private void createMember() throws Exception {
        Session admin = login("registry-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "registry-member", "password", MEMBER_PASSWORD, "role", "MEMBER"))))
                .andExpect(status().isCreated());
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
            Path root = Files.createTempDirectory("forgex-private-registry-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * Server-mode authentication (ADR-017): session login with CSRF double-submit, bearer API tokens,
 * logout and the fail-closed behavior for unauthenticated requests.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ServerAuthenticationIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN = "ops-admin";
    private static final String PASSWORD = "correct horse";
    private static final String API_TOKEN = "api-client-token";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> ADMIN);
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(PASSWORD));
        registry.add("forgex.security.api-token-hash", () -> PasswordHashes.hash(API_TOKEN));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void unauthenticatedRequestsAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/v1/settings"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/api/v1/system/info")).andExpect(status().isUnauthorized());
        // Liveness health stays public.
        mockMvc.perform(get("/api/v1/system/health")).andExpect(status().isOk());
    }

    @Test
    void loginIssuesASessionCookieAndCsrfToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", ADMIN, "password", "wrong"))))
                .andExpect(status().isUnauthorized());

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", ADMIN, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value(ADMIN))
                .andExpect(jsonPath("$.data.csrfToken").isNotEmpty())
                .andExpect(cookie().exists("FORGEX_SESSION"))
                .andReturn();
        Cookie session = login.getResponse().getCookie("FORGEX_SESSION");
        assertThat(session).isNotNull();
        assertThat(session.isHttpOnly()).isTrue();

        mockMvc.perform(get("/api/v1/settings").cookie(session)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/auth/session").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authenticated").value(true));
    }

    @Test
    void stateChangingSessionRequestsRequireTheMatchingCsrfToken() throws Exception {
        Cookie session = login();

        mockMvc.perform(post("/api/v1/projects")
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"csrf-test\",\"spec\":{\"schemaVersion\":\"1\"}}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        MvcResult sessionInfo = mockMvc.perform(get("/api/v1/auth/session").cookie(session))
                .andExpect(status().isOk())
                .andReturn();
        String csrf = objectMapper
                .readTree(sessionInfo.getResponse().getContentAsString())
                .path("data")
                .path("csrfToken")
                .asText();
        assertThat(csrf).isNotEmpty();

        // With the token the request reaches the controller (rejected there for the stub spec).
        mockMvc.perform(post("/api/v1/projects")
                        .cookie(session)
                        .header("X-CSRF-Token", csrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"csrf-test\",\"spec\":{\"schemaVersion\":\"1\"}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void bearerApiTokenAuthorizesRequestsAndLogoutEndsTheSession() throws Exception {
        mockMvc.perform(get("/api/v1/settings").header("Authorization", "Bearer " + API_TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings").header("Authorization", "Bearer wrong"))
                .andExpect(status().isUnauthorized());

        Cookie session = login();
        MvcResult sessionInfo = mockMvc.perform(get("/api/v1/auth/session").cookie(session))
                .andExpect(status().isOk())
                .andReturn();
        String csrf = objectMapper
                .readTree(sessionInfo.getResponse().getContentAsString())
                .path("data")
                .path("csrfToken")
                .asText();
        mockMvc.perform(post("/api/v1/auth/logout").cookie(session).header("X-CSRF-Token", csrf))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings").cookie(session)).andExpect(status().isUnauthorized());
    }

    private Cookie login() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", ADMIN, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return login.getResponse().getCookie("FORGEX_SESSION");
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-server-auth-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

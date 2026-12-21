package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import dev.forgex.core.packages.Json;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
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
 * V2.1 OIDC single sign-on: administrators configure the identity provider, the authorization-code
 * flow verifies the ID token against the provider's JWKS and establishes a regular session with an
 * auto-provisioned account. A loopback HTTP server stands in for the identity provider.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OidcSsoApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "oidc-admin-pw";
    private static final String ISSUER = "http://localhost:%d";
    private static final String CLIENT_ID = "forgex-ui";
    private static final String CLIENT_SECRET = "oidc-client-secret";
    private static final KeyPair KEYS = generateRsaKeyPair();
    private static final AtomicReference<String> LAST_NONCE = new AtomicReference<>("");
    private static final HttpServer IDP = startIdp();
    private static final int PORT = IDP.getAddress().getPort();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "oidc-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.oidc-client-secret", () -> CLIENT_SECRET);
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @AfterAll
    static void stopIdp() {
        IDP.stop(0);
    }

    @Test
    void administratorsConfigureOidcAndTheAuthorizationCodeFlowStartsASession() throws Exception {
        Session admin = login("oidc-admin", ADMIN_PASSWORD);

        // Public status probe: disabled by default.
        mockMvc.perform(get("/api/v1/auth/oidc/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));

        // Members cannot change the OIDC configuration.
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "oidc-member", "password", "oidc-member-pw", "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("oidc-member", "oidc-member-pw");
        mockMvc.perform(put("/api/v1/settings/sso-oidc")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oidcBody(true)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/settings/sso-oidc")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oidcBody(true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.clientSecretConfigured").value(true))
                .andExpect(jsonPath("$.data.clientId").value(CLIENT_ID));
        mockMvc.perform(get("/api/v1/auth/oidc/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));

        // Invalid endpoint URLs are rejected.
        mockMvc.perform(put("/api/v1/settings/sso-oidc")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oidcBodyWithIssuer("ftp://idp.example.com")))
                .andExpect(status().isBadRequest());

        // Start the flow: the browser is redirected to the provider with state + nonce.
        MvcResult started = mockMvc.perform(get("/api/v1/auth/oidc/start").param("redirect", "/history"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String authorizeUrl = started.getResponse().getRedirectedUrl();
        assertThat(authorizeUrl).startsWith("http://localhost:" + PORT + "/authorize?");
        assertThat(authorizeUrl).contains("response_type=code").contains("client_id=" + CLIENT_ID);
        String state = query(authorizeUrl, "state");
        String nonce = query(authorizeUrl, "nonce");
        assertThat(state).isNotBlank();
        assertThat(nonce).isNotBlank();
        LAST_NONCE.set(nonce);

        // The callback exchanges the code, verifies the ID token and starts the session.
        MvcResult callback = mockMvc.perform(get("/api/v1/auth/oidc/callback")
                        .param("code", "auth-code-1")
                        .param("state", state))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        assertThat(callback.getResponse().getRedirectedUrl()).isEqualTo("/history");
        Cookie session = callback.getResponse().getCookie("FORGEX_SESSION");
        assertThat(session).isNotNull();

        // The auto-provisioned account is a MEMBER named after the identity claim.
        MvcResult sessionInfo = mockMvc.perform(get("/api/v1/auth/session").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authenticated").value(true))
                .andExpect(jsonPath("$.data.username").value("alice"))
                .andExpect(jsonPath("$.data.role").value("MEMBER"))
                .andReturn();
        assertThat(sessionInfo.getResponse().getContentAsString()).contains("alice");

        // A second login for the same identity reuses the provisioned account.
        MvcResult secondStart = mockMvc.perform(get("/api/v1/auth/oidc/start"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String secondUrl = secondStart.getResponse().getRedirectedUrl();
        LAST_NONCE.set(query(secondUrl, "nonce"));
        MvcResult secondCallback = mockMvc.perform(get("/api/v1/auth/oidc/callback")
                        .param("code", "auth-code-2")
                        .param("state", query(secondUrl, "state")))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        assertThat(secondCallback.getResponse().getRedirectedUrl()).isEqualTo("/");
        mockMvc.perform(get("/api/v1/auth/session")
                        .cookie(secondCallback.getResponse().getCookie("FORGEX_SESSION")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("alice"));

        // Unknown state and provider errors redirect back to the login page with an error.
        MvcResult badState = mockMvc.perform(get("/api/v1/auth/oidc/callback")
                        .param("code", "auth-code-3")
                        .param("state", "unknown-state"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        assertThat(badState.getResponse().getRedirectedUrl()).startsWith("/login?oidcError=");

        // Disabling OIDC closes the start endpoint again.
        mockMvc.perform(put("/api/v1/settings/sso-oidc")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oidcBody(false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        mockMvc.perform(get("/api/v1/auth/oidc/start")).andExpect(status().isNotFound());

        // Every configuration change is audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "settings.sso-oidc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.sso-oidc"));
    }

    private String oidcBody(boolean enabled) throws Exception {
        return oidcBody(enabled, "http://localhost:" + PORT);
    }

    private String oidcBodyWithIssuer(String issuer) throws Exception {
        Map<String, Object> body = oidcMap(true, issuer);
        return objectMapper.writeValueAsString(body);
    }

    private String oidcBody(boolean enabled, String issuer) throws Exception {
        return objectMapper.writeValueAsString(oidcMap(enabled, issuer));
    }

    private Map<String, Object> oidcMap(boolean enabled, String issuer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", enabled);
        body.put("issuer", issuer);
        body.put("clientId", CLIENT_ID);
        body.put("authorizationEndpoint", "http://localhost:" + PORT + "/authorize");
        body.put("tokenEndpoint", "http://localhost:" + PORT + "/token");
        body.put("jwksUri", "http://localhost:" + PORT + "/jwks");
        body.put("usernameClaim", "preferred_username");
        body.put("defaultRole", "MEMBER");
        body.put("autoProvision", true);
        body.put("redirectUri", "");
        return body;
    }

    private static String query(String url, String name) {
        Matcher matcher = Pattern.compile("[?&]" + name + "=([^&]+)").matcher(url);
        return matcher.find() ? java.net.URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8) : "";
    }

    /* ---------- loopback identity provider ---------- */

    private static HttpServer startIdp() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/jwks", exchange -> {
                byte[] body = jwksJson().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.createContext("/token", exchange -> {
                String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String body = form.contains("code=auth-code-1") || form.contains("code=auth-code-2")
                        ? "{\"token_type\":\"Bearer\",\"id_token\":\"" + idToken(LAST_NONCE.get()) + "\"}"
                        : "{\"error\":\"invalid_grant\"}";
                int status = body.contains("id_token") ? 200 : 400;
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("Could not start the test identity provider", e);
        }
    }

    private static String idToken(String nonce) {
        try {
            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("iss", "http://localhost:" + PORT);
            claims.put("aud", CLIENT_ID);
            claims.put("sub", "user-1");
            claims.put("preferred_username", "alice");
            claims.put("name", "Alice Example");
            claims.put("nonce", nonce);
            claims.put("iat", Instant.now().getEpochSecond());
            claims.put("exp", Instant.now().plusSeconds(600).getEpochSecond());
            String header = Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(Json.mapper().writeValueAsBytes(Map.of("alg", "RS256", "kid", "k1", "typ", "JWT")));
            String payload = Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(Json.mapper().writeValueAsBytes(claims));
            String signingInput = header + "." + payload;
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(KEYS.getPrivate());
            signer.update(signingInput.getBytes(StandardCharsets.UTF_8));
            return signingInput + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
        } catch (Exception e) {
            throw new IllegalStateException("Could not sign the test ID token", e);
        }
    }

    private static String jwksJson() {
        try {
            RSAPublicKey publicKey = (RSAPublicKey) KEYS.getPublic();
            Map<String, Object> key = new LinkedHashMap<>();
            key.put("kty", "RSA");
            key.put("kid", "k1");
            key.put("use", "sig");
            key.put("alg", "RS256");
            key.put("n", Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned(publicKey.getModulus())));
            key.put(
                    "e",
                    Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned(publicKey.getPublicExponent())));
            return Json.mapper().writeValueAsString(Map.of("keys", List.of(key)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] trimmed = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, trimmed, 0, trimmed.length);
            return trimmed;
        }
        return bytes;
    }

    private static KeyPair generateRsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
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
            Path root = Files.createTempDirectory("forgex-oidc-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

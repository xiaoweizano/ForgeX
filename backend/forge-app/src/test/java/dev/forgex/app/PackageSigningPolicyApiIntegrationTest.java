package dev.forgex.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.common.hash.Sha256;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.PackageSignatureVerifier;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * V2.1 package signing enforcement: registered publisher keys verify signatures; the organization
 * signing policy can require signatures and restrict publishers; writes stay administrator-only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PackageSigningPolicyApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "signing-admin-pw";
    private static final String MEMBER_PASSWORD = "signing-member-pw";
    private static final String PUBLISHER_ID = "com.acme.publisher";
    private static final KeyPair KEY_PAIR = generateKeyPair();
    private static final String PUBLIC_KEY_B64 =
            Base64.getEncoder().encodeToString(KEY_PAIR.getPublic().getEncoded());

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "signing-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void signingPolicyRequiresRegisteredSignaturesAndApprovedPublishers() throws Exception {
        Session admin = login("signing-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "signing-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("signing-member", MEMBER_PASSWORD);

        // Default policy: signatures are optional and every registered publisher is accepted.
        mockMvc.perform(get("/api/v1/settings/package-signing").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.required").value(false));
        mockMvc.perform(get("/api/v1/settings/publisher-keys").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());

        // Members cannot customize signing policy or publisher keys.
        mockMvc.perform(put("/api/v1/settings/package-signing")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"required\":true,\"allowedPublishers\":[]}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/settings/publisher-keys/" + PUBLISHER_ID)
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("publicKey", PUBLIC_KEY_B64))))
                .andExpect(status().isForbidden());

        // An administrator registers the publisher key; the registry validates ids and key material.
        mockMvc.perform(put("/api/v1/settings/publisher-keys/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("publicKey", PUBLIC_KEY_B64))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publisherId").value(PUBLISHER_ID))
                .andExpect(jsonPath("$.data.publicKey").value(PUBLIC_KEY_B64));
        mockMvc.perform(get("/api/v1/settings/publisher-keys").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].publisherId").value(PUBLISHER_ID));
        mockMvc.perform(put("/api/v1/settings/publisher-keys/Bad.Publisher")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("publicKey", PUBLIC_KEY_B64))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/settings/publisher-keys/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("publicKey", "not-a-key"))))
                .andExpect(status().isBadRequest());

        // Required signatures: an unsigned member import is rejected with SIGNATURE_REQUIRED.
        putSigningPolicy(admin, "{\"required\":true,\"allowedPublishers\":[]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.required").value(true));
        mockMvc.perform(importAs(member, providerArchive("9.7.1-signing.1", false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PACKAGE_INVALID"))
                .andExpect(jsonPath("$.data[?(@.code=='SIGNATURE_REQUIRED')]").isNotEmpty());

        // A signature verified through the registered publisher key imports and reports its status.
        mockMvc.perform(importAs(member, providerArchive("9.7.2-signing.2", true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.signature.status").value("VERIFIED"))
                .andExpect(jsonPath("$.data.signature.publisherId").value(PUBLISHER_ID))
                .andExpect(jsonPath("$.data.signature.keySource").value("REGISTRY"));

        // A publisher allowlist rejects signatures from publishers outside it.
        putSigningPolicy(admin, "{\"required\":true,\"allowedPublishers\":[\"com.acme.other.publisher\"]}")
                .andExpect(status().isOk());
        mockMvc.perform(importAs(member, providerArchive("9.7.3-signing.3", true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.data[?(@.code=='SIGNATURE_PUBLISHER_NOT_APPROVED')]")
                        .isNotEmpty());

        // Invalid policy documents are rejected.
        putSigningPolicy(admin, "{\"required\":true,\"allowedPublishers\":[\"Bad Publisher\"]}")
                .andExpect(status().isBadRequest());

        // Clearing the policy restores unsigned imports.
        putSigningPolicy(admin, "{\"required\":false,\"allowedPublishers\":[]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.required").value(false));
        mockMvc.perform(importAs(member, providerArchive("9.7.4-signing.4", false)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.signature").doesNotExist());

        // Every policy change is audited; registered keys can be removed.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "settings.package-signing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.package-signing"));
        mockMvc.perform(delete("/api/v1/settings/publisher-keys/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings/publisher-keys").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(delete("/api/v1/settings/publisher-keys/" + PUBLISHER_ID)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isNotFound());
    }

    private org.springframework.test.web.servlet.ResultActions putSigningPolicy(Session session, String body)
            throws Exception {
        return mockMvc.perform(put("/api/v1/settings/package-signing")
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private org.springframework.test.web.servlet.RequestBuilder importAs(Session session, byte[] archive) {
        return multipart("/api/v1/packages/providers/import")
                .file(new MockMultipartFile("file", "sa-token.zip", "application/zip", archive))
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf());
    }

    private byte[] providerArchive(String version, boolean signed) throws Exception {
        Path example = Paths.get(System.getProperty("forgex.repo.root", "../.."))
                .toAbsolutePath()
                .normalize()
                .resolve("examples/packages/providers/sa-token");
        Map<String, byte[]> files = new HashMap<>();
        try (Stream<Path> walk = Files.walk(example)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(example.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        String yaml = new String(files.get("provider.yaml"), StandardCharsets.UTF_8)
                .replace("version: 1.0.0", "version: " + version);
        if (signed) {
            JsonNode manifest = Json.parseYaml(yaml);
            String canonicalSha = Sha256.hex(CanonicalJson.serialize(manifest));
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(KEY_PAIR.getPrivate());
            signer.update((PackageSignatureVerifier.PAYLOAD_PREFIX + canonicalSha).getBytes(StandardCharsets.UTF_8));
            String signature = Base64.getEncoder().encodeToString(signer.sign());
            yaml = yaml
                    + "\nsigning:\n"
                    + "  publisherId: " + PUBLISHER_ID + "\n"
                    + "  keyId: signing-key-01\n"
                    + "  algorithm: SHA256withRSA\n"
                    + "  signature: " + signature + "\n";
        }
        files.put("provider.yaml", yaml.getBytes(StandardCharsets.UTF_8));
        return DeterministicZip.build(files);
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

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("Could not generate the test RSA key pair", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-signing-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

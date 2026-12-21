package dev.forgex.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.Json;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.1 OIDC ID-token verification: signature, claims, nonce and algorithm restrictions. */
class OidcTokenVerifierTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String ISSUER = "https://idp.example.com";
    private static final String CLIENT_ID = "forgex-ui";

    private static final KeyPair KEYS = generateRsaKeyPair();
    private static final String JWKS = jwksJson(KEYS);
    private static final OidcSettings SETTINGS = new OidcSettings(
            true,
            ISSUER,
            CLIENT_ID,
            "https://idp.example.com/authorize",
            "https://idp.example.com/token",
            "https://idp.example.com/jwks",
            "preferred_username",
            "MEMBER",
            true,
            "");

    private OidcTokenVerifier verifier;

    @BeforeEach
    void setUp() {
        verifier = new OidcTokenVerifier(CLOCK, uri -> JWKS);
    }

    @Test
    void verifiesAValidRs256TokenAndReturnsClaims() throws Exception {
        String token = token(claims(Map.of("nonce", "nonce-1", "preferred_username", "alice")));

        OidcTokenVerifier.VerifiedToken verified = verifier.verify(token, SETTINGS, "nonce-1");

        assertThat(verified.subject()).isEqualTo("user-1");
        assertThat(verified.issuer()).isEqualTo(ISSUER);
        assertThat(verified.claims()).containsEntry("preferred_username", "alice");
    }

    @Test
    void rejectsATamperedPayload() throws Exception {
        String token = token(claims(Map.of("nonce", "nonce-1")));
        String[] parts = token.split("\\.");
        String tamperedPayload = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(Json.mapper()
                        .writeValueAsBytes(claims(Map.of("nonce", "nonce-1", "preferred_username", "mallory"))));
        String tampered = parts[0] + "." + tamperedPayload + "." + parts[2];

        assertThatThrownBy(() -> verifier.verify(tampered, SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("signature");
    }

    @Test
    void rejectsWrongNonceIssuerAudienceAndExpiry() throws Exception {
        assertThatThrownBy(() -> verifier.verify(token(claims(Map.of("nonce", "other-nonce"))), SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("nonce");

        Map<String, Object> wrongIssuer = claims(Map.of("nonce", "nonce-1"));
        wrongIssuer.put("iss", "https://evil.example.com");
        assertThatThrownBy(() -> verifier.verify(token(wrongIssuer), SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("issuer");

        Map<String, Object> wrongAudience = claims(Map.of("nonce", "nonce-1"));
        wrongAudience.put("aud", "another-client");
        assertThatThrownBy(() -> verifier.verify(token(wrongAudience), SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("audience");

        Map<String, Object> expired = claims(Map.of("nonce", "nonce-1"));
        expired.put("exp", NOW.minusSeconds(3600).getEpochSecond());
        assertThatThrownBy(() -> verifier.verify(token(expired), SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void acceptsAnAudienceArrayContainingTheClient() throws Exception {
        Map<String, Object> claims = claims(Map.of("nonce", "nonce-1"));
        claims.put("aud", java.util.List.of("other", CLIENT_ID));

        assertThat(verifier.verify(token(claims), SETTINGS, "nonce-1").subject())
                .isEqualTo("user-1");
    }

    @Test
    void rejectsNoneAndHmacAlgorithms() throws Exception {
        String none = header("none", "k1") + "."
                + Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(Json.mapper().writeValueAsBytes(claims(Map.of("nonce", "nonce-1"))))
                + ".";
        assertThatThrownBy(() -> verifier.verify(none, SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("unsupported algorithm");

        String hs256 = header("HS256", "k1") + ".eyJub25jZSI6Im5vbmNlLTEifQ.AAAA";
        assertThatThrownBy(() -> verifier.verify(hs256, SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("unsupported algorithm");
    }

    @Test
    void rejectsAnUnknownKeyIdAndUnreachableJwks() throws Exception {
        String token = tokenWithKid(claims(Map.of("nonce", "nonce-1")), "other-kid");
        assertThatThrownBy(() -> verifier.verify(token, SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("No matching signing key");

        OidcTokenVerifier failing = new OidcTokenVerifier(CLOCK, uri -> {
            throw new IllegalStateException("unreachable");
        });
        assertThatThrownBy(() -> failing.verify(token(claims(Map.of("nonce", "nonce-1"))), SETTINGS, "nonce-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("could not be fetched");
    }

    /* ---------- token construction ---------- */

    private static Map<String, Object> claims(Map<String, Object> overrides) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", ISSUER);
        claims.put("aud", CLIENT_ID);
        claims.put("sub", "user-1");
        claims.put("exp", NOW.plusSeconds(600).getEpochSecond());
        claims.put("iat", NOW.getEpochSecond());
        claims.putAll(overrides);
        return claims;
    }

    private static String token(Map<String, Object> claims) throws Exception {
        return tokenWithKid(claims, "k1");
    }

    private static String tokenWithKid(Map<String, Object> claims, String kid) throws Exception {
        String signingInput = header("RS256", kid) + "."
                + Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(Json.mapper().writeValueAsBytes(claims));
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(KEYS.getPrivate());
        signer.update(signingInput.getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
        return signingInput + "." + signature;
    }

    private static String header(String alg, String kid) {
        try {
            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(Json.mapper().writeValueAsBytes(Map.of("alg", alg, "kid", kid, "typ", "JWT")));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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

    private static String jwksJson(KeyPair keys) {
        RSAPublicKey publicKey = (RSAPublicKey) keys.getPublic();
        Map<String, Object> key = new LinkedHashMap<>();
        key.put("kty", "RSA");
        key.put("kid", "k1");
        key.put("use", "sig");
        key.put("alg", "RS256");
        key.put("n", Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned(publicKey.getModulus())));
        key.put("e", Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned(publicKey.getPublicExponent())));
        try {
            JsonNode node = Json.mapper().valueToTree(Map.of("keys", java.util.List.of(key)));
            return Json.mapper().writeValueAsString(node);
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
}

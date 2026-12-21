package dev.forgex.api.security.oidc;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.Json;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verifies OIDC ID tokens (V2.1) with the JDK's own cryptography — no external JOSE library.
 * Supported algorithms are RS256/384/512 and ES256/384/512; {@code none} and HMAC algorithms are
 * rejected. Signatures are checked against the JWKS document of the configured issuer (fetched over
 * HTTP with a bounded timeout and cached briefly), then the standard claims are validated:
 * {@code iss}, {@code aud}, {@code exp}/{@code nbf} (60 s leeway) and the per-login {@code nonce}.
 */
public class OidcTokenVerifier {

    private static final Set<String> SUPPORTED_ALGORITHMS =
            Set.of("RS256", "RS384", "RS512", "ES256", "ES384", "ES512");
    private static final Duration LEEWAY = Duration.ofSeconds(60);
    private static final Duration JWKS_TTL = Duration.ofSeconds(60);

    /** Fetches the JWKS document text for a URI (overridable in tests). */
    public interface JwksFetcher {
        String fetch(String jwksUri);
    }

    /** Result of a verified ID token: the claims needed to map the user. */
    public record VerifiedToken(String subject, String issuer, Map<String, Object> claims, Instant expiresAt) {}

    private final JwksFetcher jwksFetcher;
    private final Clock clock;
    private final Map<String, CachedJwks> jwksCache = new ConcurrentHashMap<>();

    public OidcTokenVerifier(Clock clock) {
        this(clock, defaultFetcher());
    }

    public OidcTokenVerifier(Clock clock, JwksFetcher jwksFetcher) {
        this.clock = clock;
        this.jwksFetcher = jwksFetcher;
    }

    /**
     * Verifies an ID token for the given settings and nonce. Any failure raises 401
     * {@code UNAUTHORIZED} with a stable message; a valid token returns its claims.
     */
    public VerifiedToken verify(String idToken, OidcSettings settings, String expectedNonce) {
        if (idToken == null || idToken.isBlank()) {
            throw unauthorized("The identity provider did not return an ID token.");
        }
        String[] parts = idToken.split("\\.", -1);
        if (parts.length != 3) {
            throw unauthorized("The ID token is malformed.");
        }
        JsonNode header;
        JsonNode payload;
        try {
            header = Json.parseJson(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8));
            payload = Json.parseJson(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw unauthorized("The ID token is malformed.");
        }
        String alg = header.path("alg").asText("");
        if (!SUPPORTED_ALGORITHMS.contains(alg)) {
            throw unauthorized("The ID token uses an unsupported algorithm.");
        }
        String kid = header.path("kid").asText("");
        byte[] signature;
        try {
            signature = Base64.getUrlDecoder().decode(parts[2]);
        } catch (IllegalArgumentException e) {
            throw unauthorized("The ID token signature is malformed.");
        }
        PublicKey key = findKey(settings.jwksUri(), kid);
        if (key == null) {
            throw unauthorized("No matching signing key was found for the ID token.");
        }
        if (!verifySignature(alg, key, (parts[0] + "." + parts[1]).getBytes(StandardCharsets.UTF_8), signature)) {
            throw unauthorized("The ID token signature is invalid.");
        }
        validateClaims(payload, settings, expectedNonce);
        @SuppressWarnings("unchecked")
        Map<String, Object> claims = Json.convert(payload, Map.class);
        Instant expiresAt = Instant.ofEpochSecond(payload.path("exp").asLong());
        return new VerifiedToken(
                payload.path("sub").asText(""), payload.path("iss").asText(""), claims, expiresAt);
    }

    private void validateClaims(JsonNode payload, OidcSettings settings, String expectedNonce) {
        Instant now = clock.instant();
        String issuer = payload.path("iss").asText("");
        if (!issuer.equals(settings.issuer())) {
            throw unauthorized("The ID token issuer does not match the configured issuer.");
        }
        boolean audienceMatches = false;
        JsonNode aud = payload.path("aud");
        if (aud.isTextual()) {
            audienceMatches = settings.clientId().equals(aud.asText());
        } else if (aud.isArray()) {
            for (JsonNode entry : aud) {
                if (settings.clientId().equals(entry.asText())) {
                    audienceMatches = true;
                    break;
                }
            }
        }
        if (!audienceMatches) {
            throw unauthorized("The ID token audience does not include this client.");
        }
        long exp = payload.path("exp").asLong(0);
        if (exp == 0 || now.isAfter(Instant.ofEpochSecond(exp).plus(LEEWAY))) {
            throw unauthorized("The ID token has expired.");
        }
        if (payload.hasNonNull("nbf")) {
            long nbf = payload.path("nbf").asLong(0);
            if (now.plus(LEEWAY).isBefore(Instant.ofEpochSecond(nbf))) {
                throw unauthorized("The ID token is not valid yet.");
            }
        }
        if (expectedNonce != null && !expectedNonce.isBlank()) {
            if (!expectedNonce.equals(payload.path("nonce").asText(""))) {
                throw unauthorized("The ID token nonce does not match this login attempt.");
            }
        }
        if (payload.path("sub").asText("").isBlank()) {
            throw unauthorized("The ID token carries no subject.");
        }
    }

    private PublicKey findKey(String jwksUri, String kid) {
        JsonNode jwks = jwks(jwksUri);
        List<PublicKey> candidates = new ArrayList<>();
        for (JsonNode keyNode : jwks.path("keys")) {
            String keyId = keyNode.path("kid").asText("");
            if (!kid.isEmpty() && !keyId.isEmpty() && !kid.equals(keyId)) {
                continue;
            }
            PublicKey key = toPublicKey(keyNode);
            if (key != null) {
                if (kid.isEmpty() || kid.equals(keyId)) {
                    candidates.add(key);
                }
            }
        }
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    private JsonNode jwks(String jwksUri) {
        Instant now = clock.instant();
        CachedJwks cached = jwksCache.get(jwksUri);
        if (cached != null && cached.fetchedAt().plus(JWKS_TTL).isAfter(now)) {
            return cached.document();
        }
        String text;
        try {
            text = jwksFetcher.fetch(jwksUri);
        } catch (RuntimeException e) {
            throw unauthorized("The identity provider's signing keys could not be fetched.");
        }
        JsonNode document;
        try {
            document = Json.parseJson(text);
        } catch (RuntimeException e) {
            throw unauthorized("The identity provider's signing keys are malformed.");
        }
        jwksCache.put(jwksUri, new CachedJwks(document, now));
        return document;
    }

    private static PublicKey toPublicKey(JsonNode key) {
        String kty = key.path("kty").asText("");
        try {
            if ("RSA".equals(kty)) {
                BigInteger n = new BigInteger(
                        1, Base64.getUrlDecoder().decode(key.path("n").asText("")));
                BigInteger e = new BigInteger(
                        1, Base64.getUrlDecoder().decode(key.path("e").asText("")));
                return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n, e));
            }
            if ("EC".equals(kty)) {
                String crv = key.path("crv").asText("");
                String curve = switch (crv) {
                    case "P-256" -> "secp256r1";
                    case "P-384" -> "secp384r1";
                    case "P-521" -> "secp521r1";
                    default -> null;
                };
                if (curve == null) {
                    return null;
                }
                BigInteger x = new BigInteger(
                        1, Base64.getUrlDecoder().decode(key.path("x").asText("")));
                BigInteger y = new BigInteger(
                        1, Base64.getUrlDecoder().decode(key.path("y").asText("")));
                AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
                parameters.init(new ECGenParameterSpec(curve));
                ECParameterSpec spec = parameters.getParameterSpec(ECParameterSpec.class);
                return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), spec));
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    private static boolean verifySignature(String alg, PublicKey key, byte[] signingInput, byte[] signature) {
        String jcaAlgorithm = switch (alg) {
            case "RS256" -> "SHA256withRSA";
            case "RS384" -> "SHA384withRSA";
            case "RS512" -> "SHA512withRSA";
            case "ES256" -> "SHA256withECDSA";
            case "ES384" -> "SHA384withECDSA";
            case "ES512" -> "SHA512withECDSA";
            default -> null;
        };
        if (jcaAlgorithm == null) {
            return false;
        }
        try {
            Signature verifier = Signature.getInstance(jcaAlgorithm);
            verifier.initVerify(key);
            verifier.update(signingInput);
            return verifier.verify(signature);
        } catch (Exception e) {
            return false;
        }
    }

    private static JwksFetcher defaultFetcher() {
        java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
                .build();
        return uri -> {
            try {
                java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(uri))
                        .timeout(Duration.ofSeconds(5))
                        .GET()
                        .build();
                java.net.http.HttpResponse<String> response =
                        client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) {
                    throw new IllegalStateException("JWKS fetch failed with status " + response.statusCode());
                }
                return response.body();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("JWKS fetch failed", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("JWKS fetch interrupted", e);
            }
        };
    }

    private static ForgeXException unauthorized(String message) {
        return new ForgeXException(ApiErrorCode.UNAUTHORIZED, message);
    }

    /** Clears the JWKS cache (tests). */
    public void clearCache() {
        jwksCache.clear();
    }

    private record CachedJwks(JsonNode document, Instant fetchedAt) {}
}

package dev.forgex.core.packages;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;

/**
 * Verifies the detached-signature metadata a package may carry (manifest {@code signing} block).
 *
 * <p>V1 semantics: a present signature is verified when the publisher's public key is provided;
 * an invalid signature is a hard validation error, while absent metadata is accepted (verification
 * becomes mandatory in V2.1). The signed payload is the ASCII string
 * {@code forgex-manifest-v1:<canonical-manifest-sha256-hex>}, where the canonical form is the
 * manifest's canonical JSON with the {@code signing} block removed — so the signature covers the
 * package identity and content declarations without the self-referential signature itself.
 */
public final class PackageSignatureVerifier {

    /** Prefix of the signed payload, followed by the canonical manifest SHA-256 hex. */
    public static final String PAYLOAD_PREFIX = "forgex-manifest-v1:";

    private PackageSignatureVerifier() {}

    /** Signing metadata as parsed from the manifest. */
    public record SigningMetadata(String publisherId, String keyId, String algorithm, String signature) {

        public SigningMetadata {
            Objects.requireNonNull(publisherId, "publisherId");
            Objects.requireNonNull(keyId, "keyId");
            Objects.requireNonNull(algorithm, "algorithm");
            Objects.requireNonNull(signature, "signature");
        }
    }

    public enum Result {
        /** No signing metadata present: accepted in V1, verification is not applicable. */
        NOT_SIGNED,
        /** Metadata present and the signature verified against the provided public key. */
        VERIFIED,
        /** Metadata present but malformed, the key is unusable, or the signature does not match. */
        INVALID
    }

    /**
     * Verifies the signature over {@code forgex-manifest-v1:<canonical-manifest-sha256>} using the
     * Base64-encoded X.509 SubjectPublicKeyInfo of the publisher's public key. Any cryptographic
     * or key-format failure maps to {@link Result#INVALID}: a broken signature is never accepted.
     */
    public static Result verify(SigningMetadata metadata, String canonicalManifestSha256Hex, String base64PublicKey) {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(canonicalManifestSha256Hex, "canonicalManifestSha256Hex");
        if (base64PublicKey == null || base64PublicKey.isBlank()) {
            return Result.INVALID;
        }
        byte[] signature;
        try {
            signature = Base64.getDecoder().decode(metadata.signature());
        } catch (IllegalArgumentException e) {
            return Result.INVALID;
        }
        try {
            byte[] keyBytes = Base64.getDecoder().decode(base64PublicKey);
            String keyAlgorithm = metadata.algorithm().contains("Ed25519")
                    ? "Ed25519"
                    : metadata.algorithm().startsWith("SHA256withECDSA") ? "EC" : "RSA";
            PublicKey publicKey = KeyFactory.getInstance(keyAlgorithm).generatePublic(new X509EncodedKeySpec(keyBytes));
            Signature verifier = Signature.getInstance(metadata.algorithm());
            verifier.initVerify(publicKey);
            verifier.update((PAYLOAD_PREFIX + canonicalManifestSha256Hex.toLowerCase(Locale.ROOT))
                    .getBytes(StandardCharsets.UTF_8));
            return verifier.verify(signature) ? Result.VERIFIED : Result.INVALID;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return Result.INVALID;
        }
    }
}

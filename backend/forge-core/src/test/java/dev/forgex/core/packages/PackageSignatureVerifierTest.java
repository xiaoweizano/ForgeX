package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.common.hash.Sha256;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** Verifies the detached-signature metadata verification used for publisher identity groundwork. */
class PackageSignatureVerifierTest {

    private static final String ARCHIVE_SHA = Sha256.hex("archive-bytes");

    @Test
    void aValidSignatureVerifies() throws Exception {
        KeyPair keyPair = rsaKeyPair();
        String signature = sign(keyPair, ARCHIVE_SHA);
        var metadata = new PackageSignatureVerifier.SigningMetadata(
                "org.example.publisher", "ABCD1234", "SHA256withRSA", signature);

        var result = PackageSignatureVerifier.verify(
                metadata,
                ARCHIVE_SHA,
                Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded()));

        assertThat(result).isEqualTo(PackageSignatureVerifier.Result.VERIFIED);
    }

    @Test
    void aTamperedArchiveHashFailsVerification() throws Exception {
        KeyPair keyPair = rsaKeyPair();
        var metadata = new PackageSignatureVerifier.SigningMetadata(
                "org.example.publisher", "ABCD1234", "SHA256withRSA", sign(keyPair, ARCHIVE_SHA));

        String tampered = Sha256.hex("different-archive");
        assertThat(PackageSignatureVerifier.verify(
                        metadata,
                        tampered,
                        Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded())))
                .isEqualTo(PackageSignatureVerifier.Result.INVALID);
    }

    @Test
    void aWrongKeyFailsVerification() throws Exception {
        KeyPair signer = rsaKeyPair();
        KeyPair other = rsaKeyPair();
        var metadata = new PackageSignatureVerifier.SigningMetadata(
                "org.example.publisher", "ABCD1234", "SHA256withRSA", sign(signer, ARCHIVE_SHA));

        assertThat(PackageSignatureVerifier.verify(
                        metadata,
                        ARCHIVE_SHA,
                        Base64.getEncoder().encodeToString(other.getPublic().getEncoded())))
                .isEqualTo(PackageSignatureVerifier.Result.INVALID);
    }

    @Test
    void malformedMetadataIsInvalid() {
        var metadata = new PackageSignatureVerifier.SigningMetadata(
                "org.example.publisher", "ABCD1234", "SHA256withRSA", "not-base64!!!");
        assertThat(PackageSignatureVerifier.verify(metadata, ARCHIVE_SHA, "also-not-base64"))
                .isEqualTo(PackageSignatureVerifier.Result.INVALID);
    }

    private static KeyPair rsaKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static String sign(KeyPair keyPair, String archiveSha256Hex) throws Exception {
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(keyPair.getPrivate());
        signer.update((PackageSignatureVerifier.PAYLOAD_PREFIX + archiveSha256Hex)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signer.sign());
    }
}

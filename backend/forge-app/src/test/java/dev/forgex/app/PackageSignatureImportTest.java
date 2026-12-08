package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageInvalidException;
import dev.forgex.core.packages.PackageSignatureVerifier;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.validator.ManifestValidator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Signing-metadata groundwork (V1.1): a package whose manifest declares a signature must carry a
 * signature that verifies against the registered publisher key (configured via
 * {@code forgex.publishers}); a tampered manifest or an unregistered publisher fails the import.
 * Unsigned packages keep importing normally until V2.1 makes signatures mandatory.
 *
 * <p>The signed payload is the canonical manifest with the {@code signing} block removed, so the
 * signature covers the package identity without the self-referential signature itself.
 */
@SpringBootTest
class PackageSignatureImportTest {

    private static final Path TEST_ROOT = createTestRoot();

    /** RSA key pair generated once; the public key is registered through configuration. */
    private static final KeyPair KEY_PAIR = generateRsaKeyPair();

    private static final String PUBLIC_KEY_B64 =
            Base64.getEncoder().encodeToString(KEY_PAIR.getPublic().getEncoded());
    private static final String PUBLISHER_ID = "org.forgex.test.publisher";

    @Autowired
    PackageImportService importService;

    @Autowired
    ManifestValidator manifestValidator;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:sqlite:"
                        + TEST_ROOT
                                .resolve("data/forgex.db")
                                .toAbsolutePath()
                                .toString()
                                .replace('\\', '/')
                        + "?busy_timeout=5000&foreign_keys=true");
        registry.add("forgex.runtime.mode", () -> "local");
        registry.add("forgex.publishers[0].id", () -> PUBLISHER_ID);
        registry.add("forgex.publishers[0].public-key", () -> PUBLIC_KEY_B64);
    }

    @Test
    void unsignedPackagesStillImport() throws Exception {
        var result = importService.importPackage(importCommand(manifest("1.0.0", null)));
        assertThat(result.record().validationStatus().name()).isEqualTo("VALID");
    }

    @Test
    void correctlySignedPackageImports() throws Exception {
        var result = importService.importPackage(importCommand(manifest("1.1.0", signedBlock())));
        assertThat(result.record().validationStatus().name()).isEqualTo("VALID");
    }

    @Test
    void tamperedSigningBlockIsRejected() throws Exception {
        // The correct signature covers the canonical manifest without the signing block; a signing
        // block with a tampered key id still claims to sign the same manifest but no longer
        // matches the recorded key binding, so it must be rejected.
        String tampered = signedBlock().replace("test-key-01", "test-key-02");
        assertThatThrownBy(() -> importService.importPackage(importCommand(manifest("1.2.0", tampered))))
                .isInstanceOf(PackageInvalidException.class);
    }

    @Test
    void unregisteredPublisherIsRejected() throws Exception {
        String outsiderBlock = signedBlock().replace(PUBLISHER_ID, "org.forgex.outsider");
        assertThatThrownBy(() -> importService.importPackage(importCommand(manifest("1.3.0", outsiderBlock))))
                .isInstanceOf(PackageInvalidException.class);
    }

    /* ---------- signed manifest construction ---------- */

    /** Signs the canonical manifest (signing block removed) with the registered key. */
    private static String signedBlock() throws Exception {
        JsonNode withoutSigning = manifest("1.1.0", null);
        String canonicalSha = dev.forgex.common.hash.Sha256.hex(CanonicalJson.serialize(withoutSigning));
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(KEY_PAIR.getPrivate());
        signer.update((PackageSignatureVerifier.PAYLOAD_PREFIX + canonicalSha).getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(signer.sign());
        return """
                signing:
                  publisherId: %s
                  keyId: test-key-01
                  algorithm: SHA256withRSA
                  signature: %s
                """.formatted(PUBLISHER_ID, signature);
    }

    private static JsonNode manifest(String version, String signingBlock) {
        String signing = signingBlock == null ? "" : signingBlock + "\n";
        String yaml = """
                schemaVersion: "1"
                id: org.forgex.test.signed
                version: %s
                name: Signed Test Provider
                description: Provider for signature groundwork tests.
                category: identity
                license: Apache-2.0
                maintainers:
                  - name: Test
                %scapabilities:
                  - id: authentication
                    level: implementation
                    selection: primary
                    features:
                      - login
                compatibility:
                  java:
                    - "21"
                  buildTools:
                    - id: maven
                      versions:
                        - "3.9.x"
                minimumForgeXVersion: ">=0.7.0 <1.0.0"
                generation:
                  templateRoot: templates
                  requiresSlots:
                    - source
                  contributions:
                    - slot: source
                      source: templates/src/Dummy.java.ftl
                      target: "${packagePath}/Dummy.java"
                      strategy: create
                """.formatted(version, signing);
        return dev.forgex.core.packages.Json.parseYaml(yaml);
    }

    private static ImportCommand importCommand(JsonNode manifest) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        files.put("provider.yaml", dev.forgex.core.packages.Json.mapper().writeValueAsBytes(manifest));
        files.put("templates/src/Dummy.java.ftl", "package x;".getBytes(StandardCharsets.UTF_8));
        return new ImportCommand(
                PackageType.PROVIDER,
                DeterministicZip.build(files),
                null,
                PackageSourceType.UPLOAD,
                null,
                null,
                "test",
                null,
                false);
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

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-sig-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

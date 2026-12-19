package dev.forgex.core.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordHashesTest {

    @Test
    void hashesAndVerifiesSecrets() {
        String hash = PasswordHashes.hash("correct horse battery staple");

        assertThat(hash).startsWith("pbkdf2$600000$");
        assertThat(PasswordHashes.verify("correct horse battery staple", hash)).isTrue();
        assertThat(PasswordHashes.verify("wrong", hash)).isFalse();
    }

    @Test
    void saltsEveryHash() {
        assertThat(PasswordHashes.hash("same")).isNotEqualTo(PasswordHashes.hash("same"));
    }

    @Test
    void rejectsMalformedOrMissingHashes() {
        assertThat(PasswordHashes.verify("x", null)).isFalse();
        assertThat(PasswordHashes.verify("x", "")).isFalse();
        assertThat(PasswordHashes.verify("x", "plaintext")).isFalse();
        assertThat(PasswordHashes.verify("x", "bcrypt$1$abc$def")).isFalse();
        assertThat(PasswordHashes.verify("x", "pbkdf2$notanumber$c2FsdA==$aGFzaA=="))
                .isFalse();
        assertThat(PasswordHashes.verify(null, PasswordHashes.hash("x"))).isFalse();
    }
}

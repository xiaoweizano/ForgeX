package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** V2.1 package signing policy: setting parsing and publisher allowlist semantics. */
class SigningPolicyTest {

    @Test
    void defaultsToOptionalSignaturesAndAllPublishers() {
        SigningPolicy policy = SigningPolicy.parse(Map.of());

        assertThat(policy.required()).isFalse();
        assertThat(policy.allowedPublishers()).isEmpty();
        assertThat(policy.publisherAllowed("com.acme.publisher")).isTrue();
    }

    @Test
    void parsesRequiredFlagAndPublisherAllowlist() {
        SigningPolicy policy = SigningPolicy.parse(Map.of(
                SigningPolicy.REQUIRED_KEY,
                " TRUE ",
                SigningPolicy.PUBLISHERS_KEY,
                "com.acme.publishing, com.acme.publishing ,, org.forgex.test",
                "unrelated.key",
                "ignored"));

        assertThat(policy.required()).isTrue();
        assertThat(policy.allowedPublishers()).containsExactly("com.acme.publishing", "org.forgex.test");
        assertThat(policy.publisherAllowed("com.acme.publishing")).isTrue();
        assertThat(policy.publisherAllowed("com.acme.other")).isFalse();
        assertThat(policy.publisherAllowed(null)).isFalse();
    }

    @Test
    void nonEmptyAllowlistRejectsEveryoneElseEvenWhenSignaturesAreOptional() {
        SigningPolicy policy = new SigningPolicy(false, java.util.List.of("com.acme.publishing"));

        assertThat(policy.required()).isFalse();
        assertThat(policy.publisherAllowed("com.acme.publishing")).isTrue();
        assertThat(policy.publisherAllowed("com.acme.other")).isFalse();
    }

    @Test
    void disabledPolicyIsUnrestricted() {
        SigningPolicy policy = SigningPolicy.disabled();

        assertThat(policy.required()).isFalse();
        assertThat(policy.publisherAllowed("any.publisher")).isTrue();
    }
}

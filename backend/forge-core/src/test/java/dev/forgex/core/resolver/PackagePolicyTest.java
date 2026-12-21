package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** V2.0 approved package policy: allowlists per package type and version-range enforcement. */
class PackagePolicyTest {

    @Test
    void parsesOnlyPolicySettings() {
        PackagePolicy policy = PackagePolicy.parse(Map.of(
                PackagePolicy.PROVIDER_PREFIX + "org.example.auth",
                "^1.2",
                PackagePolicy.TEMPLATE_PREFIX + "org.example.template",
                "*",
                "catalog.artifact.spring-boot-starter-web.version",
                "3.5.16"));

        assertThat(policy.providers()).containsExactly(Map.entry("org.example.auth", "^1.2"));
        assertThat(policy.templates()).containsExactly(Map.entry("org.example.template", "*"));
        assertThat(policy.enabled()).isTrue();
    }

    @Test
    void disabledPolicyApprovesEverything() {
        PackagePolicy policy = PackagePolicy.disabled();

        assertThat(policy.enabled()).isFalse();
        assertThat(policy.checkProvider("org.example.auth", "9.9.9").approved()).isTrue();
        assertThat(policy.checkTemplate("org.example.template", "9.9.9").approved())
                .isTrue();
    }

    @Test
    void emptyAllowlistLeavesThatPackageTypeUnrestricted() {
        PackagePolicy policy = new PackagePolicy(Map.of("org.example.auth", "*"), Map.of());

        assertThat(policy.checkProvider("org.example.other", "1.0.0").approved())
                .isFalse();
        assertThat(policy.checkTemplate("org.example.template", "1.0.0").approved())
                .isTrue();
    }

    @Test
    void unlistedPackagesAreRejectedWithAStableCode() {
        PackagePolicy policy = new PackagePolicy(Map.of("org.example.auth", "*"), Map.of());

        PackagePolicy.Decision decision = policy.checkProvider("org.example.unlisted", "1.0.0");

        assertThat(decision.approved()).isFalse();
        assertThat(decision.code()).isEqualTo(PackagePolicy.PROVIDER_NOT_APPROVED);
        assertThat(decision.reason()).contains("org.example.unlisted").contains("not approved");
    }

    @Test
    void versionRangesLimitApprovedVersions() {
        PackagePolicy policy = new PackagePolicy(Map.of(), Map.of("org.example.template", "^1.2.0"));

        assertThat(policy.checkTemplate("org.example.template", "1.2.0").approved())
                .isTrue();
        assertThat(policy.checkTemplate("org.example.template", "1.9.9").approved())
                .isTrue();
        PackagePolicy.Decision outside = policy.checkTemplate("org.example.template", "2.0.0");
        assertThat(outside.approved()).isFalse();
        assertThat(outside.code()).isEqualTo(PackagePolicy.TEMPLATE_NOT_APPROVED);
        assertThat(outside.reason()).contains("2.0.0").contains("^1.2.0");
    }

    @Test
    void exactAndWildcardRangesAreSupported() {
        PackagePolicy policy = new PackagePolicy(Map.of(), Map.of("org.example.template", "1.0.x"));

        assertThat(policy.checkTemplate("org.example.template", "1.0.7").approved())
                .isTrue();
        assertThat(policy.checkTemplate("org.example.template", "1.1.0").approved())
                .isFalse();

        PackagePolicy exact = new PackagePolicy(Map.of("org.example.auth", "1.0.0"), Map.of());
        assertThat(exact.checkProvider("org.example.auth", "1.0.0").approved()).isTrue();
        assertThat(exact.checkProvider("org.example.auth", "1.0.1").approved()).isFalse();
    }

    @Test
    void malformedStoredRangesFallBackToExactMatching() {
        PackagePolicy policy = new PackagePolicy(Map.of("org.example.auth", "not a range"), Map.of());

        assertThat(policy.checkProvider("org.example.auth", "not a range").approved())
                .isTrue();
        assertThat(policy.checkProvider("org.example.auth", "1.0.0").approved()).isFalse();
    }
}

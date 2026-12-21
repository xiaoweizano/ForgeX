package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Organization package policy: allowlists per package type / dependency plus license restrictions.
 */
class PackagePolicyTest {

    @Test
    void parsesOnlyPolicySettings() {
        PackagePolicy policy = PackagePolicy.parse(Map.of(
                PackagePolicy.PROVIDER_PREFIX + "org.example.auth",
                "^1.2",
                PackagePolicy.TEMPLATE_PREFIX + "org.example.template",
                "*",
                PackagePolicy.DEPENDENCY_PREFIX + "spring-boot-starter-web",
                "3.5.x",
                PackagePolicy.LICENSE_PREFIX + "Apache-2.0",
                "Apache-2.0",
                "catalog.artifact.spring-boot-starter-web.version",
                "3.5.16"));

        assertThat(policy.providers()).containsExactly(Map.entry("org.example.auth", "^1.2"));
        assertThat(policy.templates()).containsExactly(Map.entry("org.example.template", "*"));
        assertThat(policy.dependencies()).containsExactly(Map.entry("spring-boot-starter-web", "3.5.x"));
        assertThat(policy.allowedLicenses()).containsExactly("Apache-2.0");
        assertThat(policy.enabled()).isTrue();
    }

    @Test
    void disabledPolicyApprovesEverything() {
        PackagePolicy policy = PackagePolicy.disabled();

        assertThat(policy.enabled()).isFalse();
        assertThat(policy.checkProvider("org.example.auth", "9.9.9").approved()).isTrue();
        assertThat(policy.checkTemplate("org.example.template", "9.9.9").approved())
                .isTrue();
        assertThat(policy.checkDependency("some-key", "9.9.9", "org.example:dep", "GPL-3.0")
                        .approved())
                .isTrue();
        assertThat(policy.checkLicense(null, "Template", "org.example.template").approved())
                .isTrue();
    }

    @Test
    void emptyAllowlistLeavesThatDimensionUnrestricted() {
        PackagePolicy policy = new PackagePolicy(Map.of("org.example.auth", "*"), Map.of(), Map.of(), List.of());

        assertThat(policy.checkProvider("org.example.other", "1.0.0").approved())
                .isFalse();
        assertThat(policy.checkTemplate("org.example.template", "1.0.0").approved())
                .isTrue();
        assertThat(policy.checkDependency("any-key", "1.0.0", "org.example:dep", "MIT")
                        .approved())
                .isTrue();
    }

    @Test
    void unlistedPackagesAreRejectedWithAStableCode() {
        PackagePolicy policy = new PackagePolicy(Map.of("org.example.auth", "*"), Map.of(), Map.of(), List.of());

        PackagePolicy.Decision decision = policy.checkProvider("org.example.unlisted", "1.0.0");

        assertThat(decision.approved()).isFalse();
        assertThat(decision.code()).isEqualTo(PackagePolicy.PROVIDER_NOT_APPROVED);
        assertThat(decision.reason()).contains("org.example.unlisted").contains("not approved");
    }

    @Test
    void versionRangesLimitApprovedVersions() {
        PackagePolicy policy =
                new PackagePolicy(Map.of(), Map.of("org.example.template", "^1.2.0"), Map.of(), List.of());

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
        PackagePolicy policy =
                new PackagePolicy(Map.of(), Map.of("org.example.template", "1.0.x"), Map.of(), List.of());

        assertThat(policy.checkTemplate("org.example.template", "1.0.7").approved())
                .isTrue();
        assertThat(policy.checkTemplate("org.example.template", "1.1.0").approved())
                .isFalse();

        PackagePolicy exact = new PackagePolicy(Map.of("org.example.auth", "1.0.0"), Map.of(), Map.of(), List.of());
        assertThat(exact.checkProvider("org.example.auth", "1.0.0").approved()).isTrue();
        assertThat(exact.checkProvider("org.example.auth", "1.0.1").approved()).isFalse();
    }

    @Test
    void malformedStoredRangesFallBackToExactMatching() {
        PackagePolicy policy =
                new PackagePolicy(Map.of("org.example.auth", "not a range"), Map.of(), Map.of(), List.of());

        assertThat(policy.checkProvider("org.example.auth", "not a range").approved())
                .isTrue();
        assertThat(policy.checkProvider("org.example.auth", "1.0.0").approved()).isFalse();
    }

    @Test
    void dependencyAllowlistChecksCatalogKeysAndRanges() {
        PackagePolicy policy = new PackagePolicy(
                Map.of(),
                Map.of(),
                new java.util.LinkedHashMap<>(Map.of("spring-boot-starter-web", "3.5.x")),
                List.of());

        assertThat(policy.checkDependency(
                                "spring-boot-starter-web",
                                "3.5.16",
                                "org.springframework.boot:spring-boot-starter-web",
                                "Apache-2.0")
                        .approved())
                .isTrue();

        PackagePolicy.Decision unlisted =
                policy.checkDependency("caffeine", "3.2.0", "com.github.ben-manes.caffeine:caffeine", "Apache-2.0");
        assertThat(unlisted.approved()).isFalse();
        assertThat(unlisted.code()).isEqualTo(PackagePolicy.DEPENDENCY_NOT_APPROVED);
        assertThat(unlisted.reason()).contains("caffeine").contains("not approved");

        PackagePolicy.Decision outOfRange = policy.checkDependency(
                "spring-boot-starter-web", "4.0.0", "org.springframework.boot:spring-boot-starter-web", "Apache-2.0");
        assertThat(outOfRange.approved()).isFalse();
        assertThat(outOfRange.reason()).contains("4.0.0").contains("3.5.x");

        PackagePolicy.Decision uncataloged =
                policy.checkDependency(null, "1.0.0", "org.example:direct-dependency", "Apache-2.0");
        assertThat(uncataloged.approved()).isFalse();
        assertThat(uncataloged.code()).isEqualTo(PackagePolicy.DEPENDENCY_NOT_APPROVED);
        assertThat(uncataloged.reason()).contains("no compatibility-catalog key");
    }

    @Test
    void licenseAllowlistIsCaseInsensitiveAndRequiresMetadata() {
        PackagePolicy policy = new PackagePolicy(Map.of(), Map.of(), Map.of(), List.of("Apache-2.0", "MIT"));

        assertThat(policy.checkLicense("Apache-2.0", "Template", "org.example.template")
                        .approved())
                .isTrue();
        assertThat(policy.checkLicense("apache-2.0", "Dependency", "org.example:dep")
                        .approved())
                .isTrue();

        PackagePolicy.Decision forbidden = policy.checkLicense("GPL-3.0", "Dependency", "org.example:dep");
        assertThat(forbidden.approved()).isFalse();
        assertThat(forbidden.code()).isEqualTo(PackagePolicy.LICENSE_NOT_APPROVED);
        assertThat(forbidden.reason()).contains("GPL-3.0").contains("Apache-2.0");

        PackagePolicy.Decision missing = policy.checkLicense(null, "Provider", "org.example.auth");
        assertThat(missing.approved()).isFalse();
        assertThat(missing.reason()).contains("no license");
    }

    @Test
    void dependencyCheckAppliesTheLicenseAllowlistToo() {
        PackagePolicy policy = new PackagePolicy(Map.of(), Map.of(), Map.of(), List.of("Apache-2.0"));

        PackagePolicy.Decision decision =
                policy.checkDependency("caffeine", "3.2.0", "com.github.ben-manes.caffeine:caffeine", "GPL-3.0");
        assertThat(decision.approved()).isFalse();
        assertThat(decision.code()).isEqualTo(PackagePolicy.LICENSE_NOT_APPROVED);
    }
}

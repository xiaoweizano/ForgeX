package dev.forgex.core.resolver;

import dev.forgex.core.packages.SemVer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Organization package policy (V2.0/V2.1): allowlists of providers, templates and catalogued
 * dependencies — each with a version range — plus an allowed-license list. Settings are stored as
 * {@code policy.approved.provider.<id>} / {@code policy.approved.template.<id>} /
 * {@code policy.approved.dependency.<catalogKey>} (version ranges) and
 * {@code policy.allowed-license.<licenseId>}. An empty allowlist means "no restriction" for that
 * dimension; the policy is active when at least one dimension has entries.
 */
public record PackagePolicy(
        Map<String, String> providers,
        Map<String, String> templates,
        Map<String, String> dependencies,
        List<String> allowedLicenses) {

    public static final String PROVIDER_PREFIX = "policy.approved.provider.";
    public static final String TEMPLATE_PREFIX = "policy.approved.template.";
    public static final String DEPENDENCY_PREFIX = "policy.approved.dependency.";
    public static final String LICENSE_PREFIX = "policy.allowed-license.";

    public static final String TEMPLATE_NOT_APPROVED = "TEMPLATE_NOT_APPROVED";
    public static final String PROVIDER_NOT_APPROVED = "PROVIDER_NOT_APPROVED";
    public static final String DEPENDENCY_NOT_APPROVED = "DEPENDENCY_NOT_APPROVED";
    public static final String LICENSE_NOT_APPROVED = "LICENSE_NOT_APPROVED";

    public PackagePolicy {
        providers = Map.copyOf(providers == null ? Map.of() : providers);
        templates = Map.copyOf(templates == null ? Map.of() : templates);
        dependencies = Map.copyOf(dependencies == null ? Map.of() : dependencies);
        allowedLicenses = List.copyOf(allowedLicenses == null ? List.of() : allowedLicenses);
    }

    /** No policy configured: every enabled package and catalogued dependency may resolve. */
    public static PackagePolicy disabled() {
        return new PackagePolicy(Map.of(), Map.of(), Map.of(), List.of());
    }

    /** Parses policy settings. Malformed or blank entries are skipped; ranges are not validated here. */
    public static PackagePolicy parse(Map<String, String> settings) {
        Map<String, String> providers = new LinkedHashMap<>();
        Map<String, String> templates = new LinkedHashMap<>();
        Map<String, String> dependencies = new LinkedHashMap<>();
        List<String> licenses = new ArrayList<>();
        if (settings != null) {
            settings.forEach((key, value) -> {
                if (key == null || value == null || value.isBlank()) {
                    return;
                }
                if (key.startsWith(PROVIDER_PREFIX)) {
                    put(providers, key.substring(PROVIDER_PREFIX.length()), value);
                } else if (key.startsWith(TEMPLATE_PREFIX)) {
                    put(templates, key.substring(TEMPLATE_PREFIX.length()), value);
                } else if (key.startsWith(DEPENDENCY_PREFIX)) {
                    put(dependencies, key.substring(DEPENDENCY_PREFIX.length()), value);
                } else if (key.startsWith(LICENSE_PREFIX)) {
                    String license = key.substring(LICENSE_PREFIX.length()).strip();
                    if (!license.isBlank() && licenses.stream().noneMatch(license::equalsIgnoreCase)) {
                        licenses.add(license);
                    }
                }
            });
        }
        return new PackagePolicy(providers, templates, dependencies, licenses);
    }

    private static void put(Map<String, String> target, String key, String range) {
        if (!key.isBlank()) {
            target.put(key.strip(), range.strip());
        }
    }

    public boolean enabled() {
        return !providers.isEmpty() || !templates.isEmpty() || !dependencies.isEmpty() || !allowedLicenses.isEmpty();
    }

    public Decision checkProvider(String packageId, String version) {
        return check(providers, PROVIDER_NOT_APPROVED, "Provider", packageId, packageId, version);
    }

    public Decision checkTemplate(String packageId, String version) {
        return check(templates, TEMPLATE_NOT_APPROVED, "Template", packageId, packageId, version);
    }

    /**
     * Dependency allowlist and license check for one resolved dependency. {@code catalogKey} is the
     * compatibility-catalog key (the allowlist key) and {@code coordinates} the readable
     * group:artifact form used in diagnostics; {@code license} comes from the catalog pin.
     */
    public Decision checkDependency(String catalogKey, String version, String coordinates, String license) {
        if (!dependencies.isEmpty()) {
            if (catalogKey == null) {
                return new Decision(
                        false,
                        DEPENDENCY_NOT_APPROVED,
                        "Dependency '" + coordinates + "' has no compatibility-catalog key and is not approved"
                                + " by the organization package policy.");
            }
            Decision allowlist =
                    check(dependencies, DEPENDENCY_NOT_APPROVED, "Dependency", catalogKey, coordinates, version);
            if (!allowlist.approved()) {
                return allowlist;
            }
        }
        return checkLicense(license, "Dependency", coordinates);
    }

    /** License allowlist check; case-insensitive over SPDX-style identifiers. */
    public Decision checkLicense(String license, String kind, String subject) {
        if (allowedLicenses.isEmpty()) {
            return Decision.allowed();
        }
        if (license == null || license.isBlank()) {
            return new Decision(
                    false,
                    LICENSE_NOT_APPROVED,
                    kind + " '" + subject + "' declares no license; the organization policy only allows "
                            + allowedLicenses + ".");
        }
        String normalized = license.strip().toLowerCase(Locale.ROOT);
        boolean allowed = allowedLicenses.stream()
                .anyMatch(item -> item.toLowerCase(Locale.ROOT).equals(normalized));
        if (!allowed) {
            return new Decision(
                    false,
                    LICENSE_NOT_APPROVED,
                    kind + " '" + subject + "' uses license '" + license
                            + "', which is not allowed by the organization package policy (allowed: "
                            + allowedLicenses + ").");
        }
        return Decision.allowed();
    }

    private static Decision check(
            Map<String, String> allowlist, String code, String kind, String key, String display, String version) {
        if (allowlist.isEmpty()) {
            return Decision.allowed();
        }
        String range = allowlist.get(key);
        if (range == null) {
            return new Decision(
                    false, code, kind + " '" + display + "' is not approved by the organization package policy.");
        }
        if (!covers(range, version)) {
            return new Decision(
                    false,
                    code,
                    kind + " '" + display + "' version " + version + " is outside the approved range '" + range + "'.");
        }
        return Decision.allowed();
    }

    private static boolean covers(String range, String version) {
        try {
            return VersionRange.parse(range).matches(SemVer.parse(version));
        } catch (IllegalArgumentException e) {
            // Defensive: policy ranges are validated on write; fall back to exact matching.
            return range.strip().equals(version);
        }
    }

    /** Outcome of a policy check for one resolved package version or dependency. */
    public record Decision(boolean approved, String code, String reason) {

        static Decision allowed() {
            return new Decision(true, null, null);
        }

        public Decision {
            if (!approved) {
                Objects.requireNonNull(code, "code");
                Objects.requireNonNull(reason, "reason");
            }
        }
    }
}

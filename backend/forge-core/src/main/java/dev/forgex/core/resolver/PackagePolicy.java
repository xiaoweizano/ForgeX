package dev.forgex.core.resolver;

import dev.forgex.core.packages.SemVer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Organization package policy (V2.0 "approved package policies"): an administrator may declare the
 * packages — and optional version ranges — that resolutions may use. Settings are stored as
 * {@code policy.approved.provider.<packageId>} / {@code policy.approved.template.<packageId>} with
 * a version range value ({@code *}, exact, wildcard, {@code ^}, {@code ~} or a comparator set). An
 * empty map for a package type means "no restriction for that type"; the resolver only enforces a
 * policy when at least one entry of the matching type exists.
 */
public record PackagePolicy(Map<String, String> providers, Map<String, String> templates) {

    public static final String PROVIDER_PREFIX = "policy.approved.provider.";
    public static final String TEMPLATE_PREFIX = "policy.approved.template.";

    public static final String TEMPLATE_NOT_APPROVED = "TEMPLATE_NOT_APPROVED";
    public static final String PROVIDER_NOT_APPROVED = "PROVIDER_NOT_APPROVED";

    public PackagePolicy {
        providers = Map.copyOf(providers == null ? Map.of() : providers);
        templates = Map.copyOf(templates == null ? Map.of() : templates);
    }

    /** No policy configured: every enabled package may resolve. */
    public static PackagePolicy disabled() {
        return new PackagePolicy(Map.of(), Map.of());
    }

    /** Parses policy settings. Malformed or blank entries are skipped; ranges are not validated here. */
    public static PackagePolicy parse(Map<String, String> settings) {
        Map<String, String> providers = new LinkedHashMap<>();
        Map<String, String> templates = new LinkedHashMap<>();
        if (settings != null) {
            settings.forEach((key, value) -> {
                if (key == null || value == null || value.isBlank()) {
                    return;
                }
                if (key.startsWith(PROVIDER_PREFIX)) {
                    put(providers, key.substring(PROVIDER_PREFIX.length()), value);
                } else if (key.startsWith(TEMPLATE_PREFIX)) {
                    put(templates, key.substring(TEMPLATE_PREFIX.length()), value);
                }
            });
        }
        return new PackagePolicy(providers, templates);
    }

    private static void put(Map<String, String> target, String packageId, String range) {
        if (!packageId.isBlank()) {
            target.put(packageId.strip(), range.strip());
        }
    }

    public boolean enabled() {
        return !providers.isEmpty() || !templates.isEmpty();
    }

    public Decision checkProvider(String packageId, String version) {
        return check(providers, PROVIDER_NOT_APPROVED, "Provider", packageId, version);
    }

    public Decision checkTemplate(String packageId, String version) {
        return check(templates, TEMPLATE_NOT_APPROVED, "Template", packageId, version);
    }

    private static Decision check(
            Map<String, String> allowlist, String code, String kind, String packageId, String version) {
        if (allowlist.isEmpty()) {
            return Decision.allowed();
        }
        String range = allowlist.get(packageId);
        if (range == null) {
            return new Decision(
                    false, code, kind + " '" + packageId + "' is not approved by the organization package policy.");
        }
        if (!covers(range, version)) {
            return new Decision(
                    false,
                    code,
                    kind + " '" + packageId + "' version " + version + " is outside the approved range '" + range
                            + "'.");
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

    /** Outcome of a policy check for one resolved package version. */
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

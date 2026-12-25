package dev.forgex.core.resolver;

import dev.forgex.core.packages.SemVer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Organization-level compatibility matrix (V2.1): organization-specific bounds layered on top of
 * the central compatibility catalog — allowed Java versions, allowed build systems and accepted
 * version ranges for catalogued dependencies. Settings: {@code compat.java},
 * {@code compat.build-systems} (comma lists) and {@code compat.dependency.<catalogKey>} (range).
 * Empty means that dimension is unrestricted; the catalog (plus ADR-024 overrides) still decides
 * which versions exist.
 */
public record CompatibilityMatrix(
        List<String> allowedJava,
        List<String> allowedBuildSystems,
        Map<String, String> dependencyRanges,
        List<String> blockedFamilies) {

    public static final String JAVA_KEY = "compat.java";
    public static final String BUILD_SYSTEMS_KEY = "compat.build-systems";
    public static final String DEPENDENCY_PREFIX = "compat.dependency.";
    public static final String FAMILY_PREFIX = "compat.family.";
    public static final String FAMILY_SUFFIX = ".blocked";

    public static final String ORG_JAVA_NOT_ALLOWED = "ORG_JAVA_NOT_ALLOWED";
    public static final String ORG_BUILD_SYSTEM_NOT_ALLOWED = "ORG_BUILD_SYSTEM_NOT_ALLOWED";
    public static final String ORG_DEPENDENCY_NOT_ALLOWED = "ORG_DEPENDENCY_NOT_ALLOWED";
    /** V3.0 (ADR-044): the organization may block whole project families for the resolver. */
    public static final String ORG_PROJECT_FAMILY_NOT_ALLOWED = "ORG_PROJECT_FAMILY_NOT_ALLOWED";

    private static final Set<String> KNOWN_BUILD_SYSTEMS = Set.of("maven", "gradle", "npm", "pip", "go", "dotnet");

    public CompatibilityMatrix {
        allowedJava = List.copyOf(allowedJava == null ? List.of() : allowedJava);
        allowedBuildSystems = List.copyOf(allowedBuildSystems == null ? List.of() : allowedBuildSystems);
        dependencyRanges = Map.copyOf(dependencyRanges == null ? Map.of() : dependencyRanges);
        blockedFamilies = List.copyOf(blockedFamilies == null ? List.of() : blockedFamilies);
    }

    /** No organization matrix configured: the compatibility catalog alone governs. */
    public static CompatibilityMatrix disabled() {
        return new CompatibilityMatrix(List.of(), List.of(), Map.of(), List.of());
    }

    public static CompatibilityMatrix parse(Map<String, String> settings) {
        if (settings == null) {
            return disabled();
        }
        List<String> javaVersions = parseList(settings.get(JAVA_KEY));
        List<String> builds = new ArrayList<>();
        for (String system : parseList(settings.get(BUILD_SYSTEMS_KEY))) {
            String normalized = system.toLowerCase(java.util.Locale.ROOT);
            if (KNOWN_BUILD_SYSTEMS.contains(normalized) && !builds.contains(normalized)) {
                builds.add(normalized);
            }
        }
        Map<String, String> ranges = new LinkedHashMap<>();
        List<String> blockedFamilies = new ArrayList<>();
        settings.forEach((key, value) -> {
            if (key == null) {
                return;
            }
            if (key.startsWith(DEPENDENCY_PREFIX) && value != null && !value.isBlank()) {
                String catalogKey = key.substring(DEPENDENCY_PREFIX.length()).strip();
                if (!catalogKey.isEmpty()) {
                    ranges.put(catalogKey, value.strip());
                }
            }
            if (key.startsWith(FAMILY_PREFIX) && key.endsWith(FAMILY_SUFFIX) && "true".equalsIgnoreCase(value)) {
                String familyId = key.substring(FAMILY_PREFIX.length(), key.length() - FAMILY_SUFFIX.length())
                        .strip();
                if (!familyId.isEmpty() && !blockedFamilies.contains(familyId)) {
                    blockedFamilies.add(familyId);
                }
            }
        });
        return new CompatibilityMatrix(javaVersions, builds, ranges, blockedFamilies);
    }

    private static List<String> parseList(String raw) {
        List<String> values = new ArrayList<>();
        if (raw == null) {
            return values;
        }
        for (String part : raw.split(",")) {
            String value = part.strip();
            if (!value.isEmpty() && !values.contains(value)) {
                values.add(value);
            }
        }
        return values;
    }

    public boolean enabled() {
        return !allowedJava.isEmpty()
                || !allowedBuildSystems.isEmpty()
                || !dependencyRanges.isEmpty()
                || !blockedFamilies.isEmpty();
    }

    /** True when the organization matrix explicitly blocks the project family (V3.0, ADR-044). */
    public boolean familyBlocked(String familyId) {
        return familyId != null && blockedFamilies.contains(familyId);
    }

    public boolean javaAllowed(String javaVersion) {
        return allowedJava.isEmpty() || (javaVersion != null && allowedJava.contains(javaVersion));
    }

    public boolean buildSystemAllowed(String buildSystem) {
        return allowedBuildSystems.isEmpty()
                || (buildSystem != null
                        && allowedBuildSystems.contains(buildSystem.toLowerCase(java.util.Locale.ROOT)));
    }

    /** The organization range for a catalog key, or {@code null} when unrestricted. */
    public String dependencyRange(String catalogKey) {
        return catalogKey == null ? null : dependencyRanges.get(catalogKey);
    }

    public boolean dependencyVersionAllowed(String catalogKey, String version) {
        String range = dependencyRange(catalogKey);
        return range == null || versionMatches(range, version);
    }

    /** Range matching shared with the resolver's version-range grammar; malformed ranges fall back to exact. */
    public static boolean versionMatches(String range, String version) {
        try {
            return VersionRange.parse(range).matches(SemVer.parse(version));
        } catch (IllegalArgumentException e) {
            return range.strip().equals(version);
        }
    }
}

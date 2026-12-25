package dev.forgex.core.catalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Organization-level compatibility baseline overrides (V2.0): an administrator may pin a
 * catalogued artifact to a different exact version without republishing the catalog. Overrides are
 * stored as platform settings named {@code catalog.artifact.<key>.version}; unknown keys are
 * ignored (the catalog remains the single source of truth for what may be referenced, ADR-024).
 */
public final class CompatibilityCatalogOverrides {

    private static final String PREFIX = "catalog.artifact.";
    private static final String SUFFIX = ".version";

    private CompatibilityCatalogOverrides() {}

    /** Parses override settings into a key → exact version map. Malformed entries are skipped. */
    public static Map<String, String> parse(Map<String, String> settings) {
        Map<String, String> overrides = new LinkedHashMap<>();
        if (settings == null) {
            return overrides;
        }
        for (Map.Entry<String, String> entry : settings.entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.startsWith(PREFIX) || !key.endsWith(SUFFIX)) {
                continue;
            }
            String artifactKey = key.substring(PREFIX.length(), key.length() - SUFFIX.length());
            String version = entry.getValue();
            if (!artifactKey.isBlank() && version != null && !version.isBlank()) {
                overrides.put(artifactKey, version.strip());
            }
        }
        return overrides;
    }

    /**
     * Returns the catalog with the overrides applied. Only versions of catalogued artifacts can be
     * overridden; unknown keys are ignored.
     */
    public static CompatibilityCatalog apply(CompatibilityCatalog catalog, Map<String, String> settings) {
        Map<String, String> overrides = parse(settings);
        if (overrides.isEmpty()) {
            return catalog;
        }
        Map<String, CompatibilityCatalog.ArtifactPin> artifacts = new LinkedHashMap<>();
        List<String> applied = new ArrayList<>();
        for (Map.Entry<String, CompatibilityCatalog.ArtifactPin> entry :
                catalog.artifacts().entrySet()) {
            var pin = entry.getValue();
            String override = overrides.get(entry.getKey());
            if (override != null && !override.equals(pin.version())) {
                pin = new CompatibilityCatalog.ArtifactPin(
                        pin.key(), pin.groupId(), pin.artifactId(), override, pin.kind(), pin.usage(), pin.license());
                applied.add(entry.getKey());
            }
            artifacts.put(entry.getKey(), pin);
        }
        if (applied.isEmpty()) {
            return catalog;
        }
        return new CompatibilityCatalog(
                catalog.catalogVersion(),
                catalog.updatedAt(),
                catalog.forgeXVersion(),
                catalog.manifestSchemaVersion(),
                catalog.javaRequired(),
                catalog.javaTested(),
                catalog.mavenSupported(),
                catalog.mavenTested(),
                catalog.nodeTested(),
                artifacts,
                catalog.projectFamilies(),
                catalog.buildSystemPins());
    }
}

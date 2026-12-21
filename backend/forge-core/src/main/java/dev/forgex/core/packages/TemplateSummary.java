package dev.forgex.core.packages;

import java.util.List;

/**
 * Catalog summary of a template package. The summary reflects the version that is actually in
 * effect (the enabled one); {@code installedVersions} counts non-tombstoned versions and
 * {@code updateAvailable} reports a newer valid disabled version (package update UX).
 * {@code metadata} carries discovery metadata from the manifest (license, publisher, deprecation).
 */
public record TemplateSummary(
        String packageId,
        String name,
        String version,
        String description,
        String projectKind,
        List<String> buildSystems,
        List<String> providesCapabilities,
        LifecycleStatus lifecycleStatus,
        TrustLevel trustLevel,
        int installedVersions,
        boolean updateAvailable,
        PackageMetadata metadata,
        boolean curated) {

    public TemplateSummary {
        buildSystems = List.copyOf(buildSystems);
        providesCapabilities = List.copyOf(providesCapabilities);
        if (metadata == null) {
            metadata = new PackageMetadata(null, null, null, null, null);
        }
    }
}

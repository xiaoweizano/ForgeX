package dev.forgex.core.packages;

import java.util.List;

/**
 * Catalog summary of a provider package. The summary reflects the version that is actually in
 * effect (the enabled one); {@code installedVersions} counts non-tombstoned versions and
 * {@code updateAvailable} reports a newer valid disabled version (package update UX).
 */
public record ProviderSummary(
        String packageId,
        String name,
        String version,
        String description,
        String category,
        List<String> capabilities,
        LifecycleStatus lifecycleStatus,
        TrustLevel trustLevel,
        int installedVersions,
        boolean updateAvailable) {

    public ProviderSummary {
        capabilities = List.copyOf(capabilities);
    }
}

package dev.forgex.core.packages;

import java.util.List;

/** Catalog summary of a provider package (latest version). */
public record ProviderSummary(
        String packageId,
        String name,
        String version,
        String description,
        String category,
        List<String> capabilities,
        LifecycleStatus lifecycleStatus,
        TrustLevel trustLevel) {

    public ProviderSummary {
        capabilities = List.copyOf(capabilities);
    }
}

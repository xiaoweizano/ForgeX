package dev.forgex.core.packages;

import java.util.List;

/** Catalog summary of a template package (latest version). */
public record TemplateSummary(
        String packageId,
        String name,
        String version,
        String description,
        String projectKind,
        List<String> buildSystems,
        List<String> providesCapabilities,
        LifecycleStatus lifecycleStatus,
        TrustLevel trustLevel) {

    public TemplateSummary {
        buildSystems = List.copyOf(buildSystems);
        providesCapabilities = List.copyOf(providesCapabilities);
    }
}

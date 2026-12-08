package dev.forgex.core.catalog;

import java.util.List;
import java.util.Objects;

/** One capability definition from the official catalog. */
public record CapabilityDefinition(
        String id,
        String name,
        String description,
        String domain,
        String status,
        String satisfaction,
        boolean singlePrimary,
        boolean allowSupporting,
        List<String> standardFeatures,
        List<String> baselineFeatures,
        String release,
        String catalogVersion) {

    public CapabilityDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(domain, "domain");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(satisfaction, "satisfaction");
        Objects.requireNonNull(release, "release");
        Objects.requireNonNull(catalogVersion, "catalogVersion");
        standardFeatures = List.copyOf(standardFeatures == null ? List.of() : standardFeatures);
        baselineFeatures = List.copyOf(baselineFeatures == null ? List.of() : baselineFeatures);
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isSelectable() {
        return "active".equals(status);
    }
}

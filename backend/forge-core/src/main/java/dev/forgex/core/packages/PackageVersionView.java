package dev.forgex.core.packages;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/** One installed version of a package as exposed by the versions endpoints. */
public record PackageVersionView(
        String instanceId,
        String version,
        ValidationStatus validationStatus,
        LifecycleStatus lifecycleStatus,
        TrustLevel trustLevel,
        PackageVisibility visibility,
        String installedBy,
        JsonNode compatibility,
        Instant createdAt) {}

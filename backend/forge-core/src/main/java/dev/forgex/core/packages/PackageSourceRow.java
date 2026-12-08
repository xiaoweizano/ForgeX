package dev.forgex.core.packages;

import java.time.Instant;
import java.util.Objects;

/** Provenance record for an installed package version. */
public record PackageSourceRow(
        String id,
        String instanceId,
        PackageType packageType,
        PackageSourceType sourceType,
        String sourceUri,
        String sourceRevision,
        String originalFilename,
        Instant createdAt) {

    public PackageSourceRow {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(packageType, "packageType");
        Objects.requireNonNull(sourceType, "sourceType");
        Objects.requireNonNull(createdAt, "createdAt");
        if (sourceUri != null && sourceUri.isBlank()) {
            sourceUri = null;
        }
        if (sourceRevision != null && sourceRevision.isBlank()) {
            sourceRevision = null;
        }
        if (originalFilename != null && originalFilename.isBlank()) {
            originalFilename = null;
        }
    }
}

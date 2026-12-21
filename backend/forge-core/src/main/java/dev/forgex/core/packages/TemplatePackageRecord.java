package dev.forgex.core.packages;

import java.time.Instant;
import java.util.Objects;

/** Installed template package version (immutable after installation). */
public record TemplatePackageRecord(
        String instanceId,
        String packageId,
        String version,
        String schemaVersion,
        String name,
        String description,
        String license,
        String projectKind,
        String manifestJson,
        String manifestSha256,
        String archiveStorageKey,
        String archiveSha256,
        long archiveSizeBytes,
        int archiveEntryCount,
        ValidationStatus validationStatus,
        String validationReportJson,
        LifecycleStatus lifecycleStatus,
        TrustLevel trustLevel,
        String minimumForgeXVersion,
        String installedBy,
        PackageVisibility visibility,
        String capabilitiesJson,
        boolean tombstoned,
        Instant createdAt,
        Instant updatedAt)
        implements InstalledPackageRecord {

    public TemplatePackageRecord {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(packageId, "packageId");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(validationStatus, "validationStatus");
        Objects.requireNonNull(lifecycleStatus, "lifecycleStatus");
        Objects.requireNonNull(trustLevel, "trustLevel");
        Objects.requireNonNull(visibility, "visibility");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    @Override
    public String capabilitiesJson() {
        return capabilitiesJson;
    }
}

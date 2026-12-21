package dev.forgex.core.packages;

import java.time.Instant;
import java.util.Objects;

/** New provider package version to persist inside a single installation transaction. */
public record ProviderInstallation(
        String instanceId,
        String packageId,
        String version,
        String schemaVersion,
        String name,
        String description,
        String license,
        String category,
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
        Instant timestamp) {

    public ProviderInstallation {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(packageId, "packageId");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(timestamp, "timestamp");
    }

    public ProviderPackageRecord toRecord(Instant createdAt) {
        return new ProviderPackageRecord(
                instanceId,
                packageId,
                version,
                schemaVersion,
                name,
                description,
                license,
                category,
                manifestJson,
                manifestSha256,
                archiveStorageKey,
                archiveSha256,
                archiveSizeBytes,
                archiveEntryCount,
                validationStatus,
                validationReportJson,
                lifecycleStatus,
                trustLevel,
                minimumForgeXVersion,
                installedBy,
                visibility,
                capabilitiesJson,
                false,
                createdAt,
                createdAt);
    }
}

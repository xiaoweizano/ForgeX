package dev.forgex.core.packages;

import java.time.Instant;
import java.util.Objects;

/** New template package version to persist inside a single installation transaction. */
public record TemplateInstallation(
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
        Instant timestamp) {

    public TemplateInstallation {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(packageId, "packageId");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(timestamp, "timestamp");
    }

    public TemplatePackageRecord toRecord(Instant createdAt) {
        return new TemplatePackageRecord(
                instanceId,
                packageId,
                version,
                schemaVersion,
                name,
                description,
                license,
                projectKind,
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

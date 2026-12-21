package dev.forgex.core.packages;

import java.time.Instant;

/** Common view of an installed package version row, independent of the package type. */
public interface InstalledPackageRecord {

    String instanceId();

    String packageId();

    String version();

    String schemaVersion();

    String name();

    String description();

    String license();

    String manifestJson();

    String manifestSha256();

    String archiveStorageKey();

    String archiveSha256();

    long archiveSizeBytes();

    int archiveEntryCount();

    ValidationStatus validationStatus();

    String validationReportJson();

    LifecycleStatus lifecycleStatus();

    TrustLevel trustLevel();

    String minimumForgeXVersion();

    String installedBy();

    /** Shared organization catalog or private to the submitter until approved (V2.0). */
    PackageVisibility visibility();

    boolean tombstoned();

    Instant createdAt();

    Instant updatedAt();

    /** JSON array of capability ids implemented (provider) or provided (template). */
    String capabilitiesJson();
}

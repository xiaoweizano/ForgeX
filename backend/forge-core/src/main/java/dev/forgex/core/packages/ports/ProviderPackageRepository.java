package dev.forgex.core.packages.ports;

import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.PackageVisibility;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port for installed provider package versions. */
public interface ProviderPackageRepository {

    Optional<ProviderPackageRecord> findByPackageIdAndVersion(String packageId, String version);

    Optional<ProviderPackageRecord> findByInstanceId(String instanceId);

    /** Page of distinct package ids having at least one matching version. */
    Page<String> listPackageIds(PageRequest request, String category, String capability, String q, boolean enabledOnly);

    /** All ENABLED+VALID, non-tombstoned versions whose capabilities_json contains the capability id. */
    List<ProviderPackageRecord> listEnabledByCapability(String capabilityId);

    /** All non-tombstoned versions of one package id. */
    List<ProviderPackageRecord> listVersions(String packageId);

    /** All non-tombstoned versions imported by one account, newest first (private submissions). */
    List<ProviderPackageRecord> listByInstalledBy(String installedBy);

    void updateLifecycle(String instanceId, LifecycleStatus status, TrustLevel trust, Instant at);

    /** Moves a version between the shared organization catalog and its private submission state. */
    void updateVisibility(String instanceId, PackageVisibility visibility, Instant at);

    /** Disables every other enabled version of the same package id. Returns the affected row count. */
    int disableOthers(String packageId, String keepInstanceId, Instant at);

    void updateValidation(String instanceId, ValidationStatus status, String reportJson, Instant at);

    void tombstone(String instanceId, Instant at);
}

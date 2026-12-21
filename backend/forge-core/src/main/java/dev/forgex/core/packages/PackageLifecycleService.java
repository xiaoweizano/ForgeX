package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.validator.ArchiveInspection;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ArchiveLimits;
import dev.forgex.core.validator.ManifestValidationResult;
import dev.forgex.core.validator.ManifestValidator;
import dev.forgex.core.validator.PackageValidationReport;
import dev.forgex.core.validator.ValidationReportJson;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * Package lifecycle use cases: enable (single active version per package id), disable, rollback,
 * logical tombstone and re-validation. Every state change writes an audit event.
 */
public class PackageLifecycleService {

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final PackageBlobStore blobStore;
    private final ArchiveInspector archiveInspector;
    private final ManifestValidator manifestValidator;
    private final ArchiveLimits limits;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PackageLifecycleService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            PackageBlobStore blobStore,
            ArchiveInspector archiveInspector,
            ManifestValidator manifestValidator,
            ArchiveLimits limits,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.blobStore = blobStore;
        this.archiveInspector = archiveInspector;
        this.manifestValidator = manifestValidator;
        this.limits = limits;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public InstalledPackageRecord enable(
            PackageType type, String packageId, String version, String actor, String traceId) {
        InstalledPackageRecord record = requireRecord(type, packageId, version);
        if (record.tombstoned()) {
            throw notFound(type, packageId, version);
        }
        if (record.validationStatus() != ValidationStatus.VALID) {
            throw new ForgeXException(
                    ApiErrorCode.PACKAGE_INVALID,
                    "Version " + version + " of '" + packageId + "' is not valid and cannot be enabled.");
        }
        if (record.lifecycleStatus() == LifecycleStatus.ENABLED) {
            return record;
        }
        Instant now = clock.instant();
        TrustLevel trust = record.trustLevel() == TrustLevel.OFFICIAL ? TrustLevel.OFFICIAL : TrustLevel.USER_APPROVED;
        updateLifecycle(type, record.instanceId(), LifecycleStatus.ENABLED, trust, now);
        publishIfPrivate(type, record, now);
        disableOthers(type, record.packageId(), record.instanceId(), now);
        InstalledPackageRecord updated = reload(type, record.instanceId());
        audit(type, "package.enable", updated, actor, traceId, now);
        return updated;
    }

    public InstalledPackageRecord disable(
            PackageType type, String packageId, String version, String actor, String traceId) {
        InstalledPackageRecord record = requireRecord(type, packageId, version);
        if (record.tombstoned()) {
            throw notFound(type, packageId, version);
        }
        if (record.lifecycleStatus() == LifecycleStatus.DISABLED) {
            return record;
        }
        Instant now = clock.instant();
        updateLifecycle(type, record.instanceId(), LifecycleStatus.DISABLED, record.trustLevel(), now);
        audit(type, "package.disable", record, actor, traceId, now);
        return reload(type, record.instanceId());
    }

    public InstalledPackageRecord rollback(
            PackageType type, String packageId, String targetVersion, String actor, String traceId) {
        InstalledPackageRecord target = requireRecord(type, packageId, targetVersion);
        if (target.tombstoned()) {
            throw notFound(type, packageId, targetVersion);
        }
        if (target.lifecycleStatus() == LifecycleStatus.ENABLED) {
            throw new ForgeXException(
                    ApiErrorCode.CONFLICT, "Version " + targetVersion + " of '" + packageId + "' is already enabled.");
        }
        if (target.validationStatus() != ValidationStatus.VALID) {
            throw new ForgeXException(
                    ApiErrorCode.PACKAGE_INVALID,
                    "Version " + targetVersion + " of '" + packageId + "' is not valid and cannot be rolled back to.");
        }
        Instant now = clock.instant();
        TrustLevel trust = target.trustLevel() == TrustLevel.OFFICIAL ? TrustLevel.OFFICIAL : TrustLevel.USER_APPROVED;
        updateLifecycle(type, target.instanceId(), LifecycleStatus.ENABLED, trust, now);
        publishIfPrivate(type, target, now);
        disableOthers(type, packageId, target.instanceId(), now);
        InstalledPackageRecord updated = reload(type, target.instanceId());
        audit(type, "package.rollback", updated, actor, traceId, now);
        return updated;
    }

    /** Logical tombstone. Blobs and rows are retained for generation history (ADR-018). */
    public void delete(PackageType type, String packageId, String version, String actor, String traceId) {
        InstalledPackageRecord record = requireRecord(type, packageId, version);
        if (record.tombstoned()) {
            return;
        }
        if (record.lifecycleStatus() == LifecycleStatus.ENABLED) {
            throw new ForgeXException(
                    ApiErrorCode.CONFLICT,
                    "Disable version " + version + " of '" + packageId + "' before deleting it.");
        }
        Instant now = clock.instant();
        tombstone(type, record.instanceId(), now);
        audit(type, "package.delete", record, actor, traceId, now);
    }

    public InstalledPackageRecord revalidate(
            PackageType type, String packageId, String version, String actor, String traceId) {
        InstalledPackageRecord record = requireRecord(type, packageId, version);
        if (record.tombstoned()) {
            throw notFound(type, packageId, version);
        }
        byte[] archive;
        try {
            archive = blobStore.read(type, record.archiveStorageKey());
        } catch (RuntimeException e) {
            throw new ForgeXException(
                    ApiErrorCode.STORAGE_UNAVAILABLE, "The package archive could not be read for validation.");
        }
        ArchiveInspection inspection = archiveInspector.inspect(type, archive, limits);
        ManifestValidationResult manifestResult =
                manifestValidator.validate(type, inspection.manifestBytes(), inspection.contents());
        PackageValidationReport combined =
                inspection.report().withAll(manifestResult.report().diagnostics());
        ValidationStatus status = combined.hasErrors() ? ValidationStatus.INVALID : ValidationStatus.VALID;
        Instant now = clock.instant();
        updateValidation(type, record.instanceId(), status, ValidationReportJson.toJson(combined, now), now);
        if (status == ValidationStatus.INVALID && record.lifecycleStatus() == LifecycleStatus.ENABLED) {
            updateLifecycle(type, record.instanceId(), LifecycleStatus.DISABLED, record.trustLevel(), now);
            audit(type, "package.auto-disable", record, actor, traceId, now);
        }
        audit(type, "package.validate", record, actor, traceId, now);
        return reload(type, record.instanceId());
    }

    private InstalledPackageRecord requireRecord(PackageType type, String packageId, String version) {
        Optional<? extends InstalledPackageRecord> record = type == PackageType.PROVIDER
                ? providerRepository.findByPackageIdAndVersion(packageId, version)
                : templateRepository.findByPackageIdAndVersion(packageId, version);
        return record.orElseThrow(() -> notFound(type, packageId, version));
    }

    private InstalledPackageRecord reload(PackageType type, String instanceId) {
        Optional<? extends InstalledPackageRecord> record = type == PackageType.PROVIDER
                ? providerRepository.findByInstanceId(instanceId)
                : templateRepository.findByInstanceId(instanceId);
        return record.orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Package version not found."));
    }

    private static ForgeXException notFound(PackageType type, String packageId, String version) {
        return new ForgeXException(
                ApiErrorCode.NOT_FOUND,
                "No installed " + type.apiName() + " version '" + packageId + "@" + version + "'.");
    }

    private void updateLifecycle(
            PackageType type, String instanceId, LifecycleStatus status, TrustLevel trust, Instant now) {
        if (type == PackageType.PROVIDER) {
            providerRepository.updateLifecycle(instanceId, status, trust, now);
        } else {
            templateRepository.updateLifecycle(instanceId, status, trust, now);
        }
    }

    /** Enabling a private submission publishes it to the shared organization catalog (V2.0). */
    private void publishIfPrivate(PackageType type, InstalledPackageRecord record, Instant now) {
        if (record.visibility() != PackageVisibility.PRIVATE) {
            return;
        }
        if (type == PackageType.PROVIDER) {
            providerRepository.updateVisibility(record.instanceId(), PackageVisibility.SHARED, now);
        } else {
            templateRepository.updateVisibility(record.instanceId(), PackageVisibility.SHARED, now);
        }
    }

    private void disableOthers(PackageType type, String packageId, String keepInstanceId, Instant now) {
        if (type == PackageType.PROVIDER) {
            providerRepository.disableOthers(packageId, keepInstanceId, now);
        } else {
            templateRepository.disableOthers(packageId, keepInstanceId, now);
        }
    }

    private void updateValidation(
            PackageType type, String instanceId, ValidationStatus status, String reportJson, Instant now) {
        if (type == PackageType.PROVIDER) {
            providerRepository.updateValidation(instanceId, status, reportJson, now);
        } else {
            templateRepository.updateValidation(instanceId, status, reportJson, now);
        }
    }

    private void tombstone(PackageType type, String instanceId, Instant now) {
        if (type == PackageType.PROVIDER) {
            providerRepository.tombstone(instanceId, now);
        } else {
            templateRepository.tombstone(instanceId, now);
        }
    }

    private void audit(
            PackageType type,
            String eventType,
            InstalledPackageRecord record,
            String actor,
            String traceId,
            Instant now) {
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor,
                "package",
                record.instanceId(),
                Json.toJson(Map.of(
                        "packageId", record.packageId(),
                        "version", record.version(),
                        "type", type.apiName(),
                        "trustLevel", record.trustLevel().name(),
                        "visibility", record.visibility().name())),
                traceId,
                now));
    }
}

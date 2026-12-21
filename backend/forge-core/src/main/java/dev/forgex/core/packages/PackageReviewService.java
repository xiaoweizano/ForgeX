package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.shared.PageRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Package publication review (V2.0 team workflow): members may submit packages through the
 * regular import endpoints — those versions always arrive VALID + DISABLED + UNTRUSTED. An
 * administrator reviews the pending list and either approves (enable, ADR-014) or rejects
 * (logical tombstone, retained for history per ADR-018).
 */
public class PackageReviewService {

    private static final int MAX_IDS = 200;

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final PackageLifecycleService lifecycleService;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PackageReviewService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            PackageLifecycleService lifecycleService,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.lifecycleService = lifecycleService;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** One package version waiting for an administrator decision. */
    public record PendingVersion(
            PackageType type,
            String instanceId,
            String packageId,
            String version,
            String name,
            TrustLevel trustLevel,
            PackageVisibility visibility,
            String installedBy,
            Instant createdAt) {}

    /** Every VALID + DISABLED + UNTRUSTED version awaiting review, newest first. */
    public List<PendingVersion> pending() {
        List<PendingVersion> pending = new ArrayList<>();
        for (String packageId : providerRepository
                .listPackageIds(new PageRequest(1, MAX_IDS), null, null, null, false)
                .items()) {
            for (ProviderPackageRecord record : providerRepository.listVersions(packageId)) {
                addIfPending(PackageType.PROVIDER, record, pending);
            }
        }
        for (String packageId : templateRepository
                .listPackageIds(new PageRequest(1, MAX_IDS), null, null, null, false)
                .items()) {
            for (TemplatePackageRecord record : templateRepository.listVersions(packageId)) {
                addIfPending(PackageType.TEMPLATE, record, pending);
            }
        }
        pending.sort((a, b) -> b.createdAt().compareTo(a.createdAt()));
        return List.copyOf(pending);
    }

    private static void addIfPending(PackageType type, InstalledPackageRecord record, List<PendingVersion> target) {
        if (record.validationStatus() == ValidationStatus.VALID
                && record.lifecycleStatus() == LifecycleStatus.DISABLED
                && record.trustLevel() == TrustLevel.UNTRUSTED
                && !record.tombstoned()) {
            target.add(new PendingVersion(
                    type,
                    record.instanceId(),
                    record.packageId(),
                    record.version(),
                    record.name(),
                    record.trustLevel(),
                    record.visibility(),
                    record.installedBy(),
                    record.createdAt()));
        }
    }

    /** Approves a pending version: enables it (disabling any other active version) and audits. */
    public InstalledPackageRecord approve(
            PackageType type, String packageId, String version, String actor, String traceId) {
        InstalledPackageRecord record = requirePending(type, packageId, version);
        InstalledPackageRecord enabled = lifecycleService.enable(type, packageId, version, actor, traceId);
        audit(type, "package.review.approve", record, actor, traceId);
        return enabled;
    }

    /** Rejects a pending version: logical tombstone (history retained) and audit. */
    public void reject(PackageType type, String packageId, String version, String actor, String traceId) {
        InstalledPackageRecord record = requirePending(type, packageId, version);
        Instant now = clock.instant();
        if (type == PackageType.PROVIDER) {
            providerRepository.tombstone(record.instanceId(), now);
        } else {
            templateRepository.tombstone(record.instanceId(), now);
        }
        audit(type, "package.review.reject", record, actor, traceId);
    }

    private InstalledPackageRecord requirePending(PackageType type, String packageId, String version) {
        InstalledPackageRecord record = find(type, packageId, version)
                .orElseThrow(() -> new ForgeXException(
                        ApiErrorCode.NOT_FOUND,
                        "No installed " + type.apiName() + " version '" + packageId + "@" + version + "'."));
        if (record.tombstoned()
                || record.validationStatus() != ValidationStatus.VALID
                || record.lifecycleStatus() != LifecycleStatus.DISABLED
                || record.trustLevel() != TrustLevel.UNTRUSTED) {
            throw new ForgeXException(
                    ApiErrorCode.CONFLICT, "Version " + version + " of '" + packageId + "' is not pending review.");
        }
        return record;
    }

    private java.util.Optional<? extends InstalledPackageRecord> find(
            PackageType type, String packageId, String version) {
        return type == PackageType.PROVIDER
                ? providerRepository.findByPackageIdAndVersion(packageId, version)
                : templateRepository.findByPackageIdAndVersion(packageId, version);
    }

    private void audit(
            PackageType type, String eventType, InstalledPackageRecord record, String actor, String traceId) {
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor == null || actor.isBlank() ? "system" : actor,
                "package",
                record.instanceId(),
                Json.toJson(Map.of(
                        "packageId", record.packageId(),
                        "version", record.version(),
                        "type", type.apiName(),
                        "installedBy", record.installedBy() == null ? "" : record.installedBy())),
                traceId,
                clock.instant()));
    }
}

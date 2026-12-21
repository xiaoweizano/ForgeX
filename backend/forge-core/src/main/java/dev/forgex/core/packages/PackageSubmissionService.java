package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/**
 * Member-owned private submissions (V2.0 private catalogs): a member may withdraw a package version
 * they submitted while it is still private and disabled. Approved versions are shared and can only
 * be handled by catalog administration (disable/delete or review reject).
 */
public class PackageSubmissionService {

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PackageSubmissionService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** Withdraws a private, not yet approved submission owned by the actor (logical tombstone). */
    public void withdraw(PackageType type, String packageId, String version, String actor, String traceId) {
        InstalledPackageRecord record = find(type, packageId, version);
        // Non-owners get the same answer as for an unknown version: other members' private
        // submissions must not be discoverable through this endpoint.
        if (!actor.equals(record.installedBy()) || record.visibility() != PackageVisibility.PRIVATE) {
            throw notFound(type, packageId, version);
        }
        if (record.lifecycleStatus() == LifecycleStatus.ENABLED) {
            throw new ForgeXException(
                    ApiErrorCode.CONFLICT,
                    "Version " + version + " of '" + packageId + "' is already part of the shared catalog"
                            + " and cannot be withdrawn.");
        }
        Instant now = clock.instant();
        if (type == PackageType.PROVIDER) {
            providerRepository.tombstone(record.instanceId(), now);
        } else {
            templateRepository.tombstone(record.instanceId(), now);
        }
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "package.submission.withdraw",
                actor,
                "package",
                record.instanceId(),
                Json.toJson(Map.of(
                        "packageId", record.packageId(),
                        "version", record.version(),
                        "type", type.apiName())),
                traceId,
                now));
    }

    private InstalledPackageRecord find(PackageType type, String packageId, String version) {
        return (type == PackageType.PROVIDER
                        ? providerRepository.findByPackageIdAndVersion(packageId, version)
                        : templateRepository.findByPackageIdAndVersion(packageId, version))
                .filter(record -> !record.tombstoned())
                .orElseThrow(() -> notFound(type, packageId, version));
    }

    private static ForgeXException notFound(PackageType type, String packageId, String version) {
        return new ForgeXException(
                ApiErrorCode.NOT_FOUND,
                "No private submission '" + packageId + "@" + version + "' of type " + type.apiName() + ".");
    }
}

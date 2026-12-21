package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import java.time.Clock;

/**
 * Pulls one package from a configured private registry (V2.2, ADR-043): downloads the archive,
 * verifies the optional pinned checksum and runs the standard import pipeline, recording registry
 * provenance and an audit event. The imported version arrives DISABLED + UNTRUSTED (members:
 * private submission; administrators/local: shared) — the usual explicit enable step is required,
 * exactly like a ZIP upload.
 */
public class PrivateRegistryImportService {

    private final PrivateRegistryService registryService;
    private final RegistryClient client;
    private final PackageImportService importService;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PrivateRegistryImportService(
            PrivateRegistryService registryService,
            RegistryClient client,
            PackageImportService importService,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.registryService = registryService;
        this.client = client;
        this.importService = importService;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public PackageImportResult importFromRegistry(
            String registryId,
            PackageType type,
            String packageId,
            String version,
            String expectedSha256,
            String actor,
            String traceId,
            PackageVisibility visibility) {
        PrivateRegistry registry = registryService
                .find(registryId)
                .orElseThrow(
                        () -> new ForgeXException(ApiErrorCode.NOT_FOUND, "No registry is configured with that id."));
        byte[] archive = client.fetchArchive(registry, type, packageId, version);
        if (expectedSha256 != null && !expectedSha256.isBlank()) {
            String actual = Sha256.hex(archive);
            if (!actual.equalsIgnoreCase(expectedSha256.strip())) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "The archive checksum does not match the pinned value (expected " + expectedSha256.strip()
                                + ", got " + actual + ").");
            }
        }
        ImportCommand command = new ImportCommand(
                type,
                archive,
                packageId + "-" + version + ".zip",
                PackageSourceType.REGISTRY,
                registry.baseUrl(),
                version,
                actor,
                traceId,
                false,
                visibility);
        PackageImportResult result = importService.importPackage(command);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "registry.package.import",
                actor == null || actor.isBlank() ? "local-operator" : actor,
                "package." + type.apiName(),
                result.record().packageId(),
                Json.toJson(java.util.Map.of(
                        "registryId",
                        registryId,
                        "packageId",
                        result.record().packageId(),
                        "version",
                        result.record().version(),
                        "archiveSha256",
                        result.record().archiveSha256())),
                traceId,
                clock.instant()));
        return result;
    }
}

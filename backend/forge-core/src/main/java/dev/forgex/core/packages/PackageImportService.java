package dev.forgex.core.packages;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.packages.ports.PackageInstallationPort;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.validator.ArchiveInspection;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ArchiveLimits;
import dev.forgex.core.validator.ManifestValidationResult;
import dev.forgex.core.validator.ManifestValidator;
import dev.forgex.core.validator.PackageValidationReport;
import dev.forgex.core.validator.ValidationDiagnostic;
import dev.forgex.core.validator.ValidationReportJson;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Import use case: archive safety, manifest validation, immutability check, blob storage and a
 * transactional installation with provenance and an audit event (ADR-013, ADR-014).
 *
 * <p>Built-in packages are seeded OFFICIAL + ENABLED; uploads start UNTRUSTED + DISABLED and need an
 * explicit enable action.
 */
public class PackageImportService {

    private final ArchiveInspector archiveInspector;
    private final ManifestValidator manifestValidator;
    private final ArchiveLimits limits;
    private final PackageBlobStore blobStore;
    private final PackageInstallationPort installationPort;
    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;
    private final Map<String, String> publisherKeys;
    private final java.util.function.Function<String, String> publisherKeyLookup;
    private final java.util.function.Supplier<SigningPolicy> signingPolicy;

    public PackageImportService(
            ArchiveInspector archiveInspector,
            ManifestValidator manifestValidator,
            ArchiveLimits limits,
            PackageBlobStore blobStore,
            PackageInstallationPort installationPort,
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this(
                archiveInspector,
                manifestValidator,
                limits,
                blobStore,
                installationPort,
                providerRepository,
                templateRepository,
                auditRepository,
                idGenerator,
                clock,
                Map.of());
    }

    public PackageImportService(
            ArchiveInspector archiveInspector,
            ManifestValidator manifestValidator,
            ArchiveLimits limits,
            PackageBlobStore blobStore,
            PackageInstallationPort installationPort,
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock,
            Map<String, String> publisherKeys) {
        this(
                archiveInspector,
                manifestValidator,
                limits,
                blobStore,
                installationPort,
                providerRepository,
                templateRepository,
                auditRepository,
                idGenerator,
                clock,
                publisherKeys,
                null,
                SigningPolicy::disabled);
    }

    public PackageImportService(
            ArchiveInspector archiveInspector,
            ManifestValidator manifestValidator,
            ArchiveLimits limits,
            PackageBlobStore blobStore,
            PackageInstallationPort installationPort,
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock,
            Map<String, String> publisherKeys,
            java.util.function.Function<String, String> publisherKeyLookup,
            java.util.function.Supplier<SigningPolicy> signingPolicy) {
        this.archiveInspector = archiveInspector;
        this.manifestValidator = manifestValidator;
        this.limits = limits;
        this.blobStore = blobStore;
        this.installationPort = installationPort;
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.publisherKeys = Map.copyOf(Objects.requireNonNull(publisherKeys, "publisherKeys"));
        this.publisherKeyLookup = publisherKeyLookup;
        this.signingPolicy = signingPolicy == null ? SigningPolicy::disabled : signingPolicy;
    }

    public PackageImportResult importPackage(ImportCommand command) {
        byte[] content = command.content() == null ? new byte[0] : command.content();
        if (content.length == 0) {
            throw invalid(PackageValidationReport.empty()
                    .with(ValidationDiagnostic.error(
                            "EMPTY_ARCHIVE",
                            null,
                            "The uploaded archive is empty.",
                            "Select a non-empty package ZIP.")));
        }
        if (!isZip(content)) {
            throw new ForgeXException(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE, "The uploaded file is not a ZIP archive.");
        }

        ArchiveInspection inspection = archiveInspector.inspect(command.type(), content, limits);
        if (inspection.report().hasErrors() || inspection.manifestBytes() == null) {
            throw invalid(inspection.report());
        }
        ManifestValidationResult manifestResult =
                manifestValidator.validate(command.type(), inspection.manifestBytes(), inspection.contents());
        PackageValidationReport combined =
                inspection.report().withAll(manifestResult.report().diagnostics());
        if (manifestResult.manifest() == null || combined.hasErrors()) {
            throw invalid(combined);
        }

        var manifest = manifestResult.manifest();
        String packageId = manifest.path("id").asText();
        String version = manifest.path("version").asText();
        try {
            SemVer.parse(version);
        } catch (IllegalArgumentException e) {
            throw invalid(combined.with(ValidationDiagnostic.error(
                    "VERSION_INVALID", "/version", "Version must be valid SemVer 2.0.0.", null)));
        }

        // Signing (V1.1 groundwork, V2.1 enforcement): a declared signature over the canonical
        // manifest (signing block removed) must verify against a publisher key — from the static
        // configuration first, then the registered publisher keys. When the organization policy
        // requires signatures, unsigned non-builtin packages are rejected; a configured publisher
        // allowlist additionally constrains signed packages.
        SigningPolicy policy = signingPolicy.get();
        PackageSignatureInfo signatureInfo = PackageSignatureInfo.NONE;
        JsonNode signing = manifest.path("signing");
        if (signing.isObject()) {
            var metadata = new PackageSignatureVerifier.SigningMetadata(
                    signing.path("publisherId").asText(),
                    signing.path("keyId").asText(),
                    signing.path("algorithm").asText(),
                    signing.path("signature").asText());
            var withoutSigning = manifest.deepCopy();
            ((com.fasterxml.jackson.databind.node.ObjectNode) withoutSigning).remove("signing");
            String canonicalManifestSha = Sha256.hex(CanonicalJson.serialize(withoutSigning));
            String publisherKey = publisherKeys.get(metadata.publisherId());
            boolean fromRegistry = false;
            if (publisherKey == null || publisherKey.isBlank()) {
                publisherKey = publisherKeyLookup == null ? null : publisherKeyLookup.apply(metadata.publisherId());
                fromRegistry = publisherKey != null && !publisherKey.isBlank();
            }
            var result = PackageSignatureVerifier.verify(metadata, canonicalManifestSha, publisherKey);
            if (result == PackageSignatureVerifier.Result.INVALID) {
                throw invalid(combined.with(ValidationDiagnostic.error(
                        "SIGNATURE_INVALID",
                        "/signing",
                        "The package signature is present but did not verify against the registered"
                                + " publisher key.",
                        "Publish the package with a correct signature, or remove the signing block if"
                                + " the package is unsigned.")));
            }
            if (!command.builtin() && !policy.publisherAllowed(metadata.publisherId())) {
                throw invalid(combined.with(ValidationDiagnostic.error(
                        "SIGNATURE_PUBLISHER_NOT_APPROVED",
                        "/signing/publisherId",
                        "Publisher '" + metadata.publisherId() + "' is not approved by the organization"
                                + " package signing policy.",
                        "Ask an administrator to approve the publisher or sign with an approved publisher key.")));
            }
            signatureInfo = new PackageSignatureInfo(
                    metadata.publisherId(), metadata.keyId(), PackageSignatureInfo.Status.VERIFIED, fromRegistry);
        } else if (!command.builtin() && policy.required()) {
            throw invalid(combined.with(ValidationDiagnostic.error(
                    "SIGNATURE_REQUIRED",
                    "/signing",
                    "The organization requires signed packages.",
                    "Add a signing block to the manifest and sign it with a registered publisher key.")));
        }

        String manifestJson = CanonicalJson.serialize(manifest);
        String manifestSha256 = Sha256.hex(manifestJson);
        String archiveSha256 = Sha256.hex(content);
        Instant now = clock.instant();

        Optional<? extends InstalledPackageRecord> existing = findExisting(command.type(), packageId, version);
        if (existing.isPresent()) {
            InstalledPackageRecord record = existing.get();
            if (archiveSha256.equals(record.archiveSha256()) && manifestSha256.equals(record.manifestSha256())) {
                return new PackageImportResult(record, combined, true, signatureInfo);
            }
            throw new ForgeXException(
                    ApiErrorCode.PACKAGE_VERSION_IMMUTABLE,
                    "Version "
                            + version
                            + " of '"
                            + packageId
                            + "' is already installed with different content. Publish a new version instead.");
        }

        String storageKey = blobStore.store(command.type(), content);
        String instanceId = idGenerator.generate();
        TrustLevel trust = command.builtin() ? TrustLevel.OFFICIAL : TrustLevel.UNTRUSTED;
        LifecycleStatus lifecycle = command.builtin() ? LifecycleStatus.ENABLED : LifecycleStatus.DISABLED;
        String reportJson = ValidationReportJson.toJson(combined, now);

        PackageSourceRow source = new PackageSourceRow(
                idGenerator.generate(),
                instanceId,
                command.type(),
                command.sourceType(),
                command.sourceUri(),
                command.sourceRevision(),
                command.originalFilename(),
                now);
        AuditEvent audit = new AuditEvent(
                idGenerator.generate(),
                "package.import",
                command.actor(),
                "package",
                instanceId,
                Json.toJson(Map.of(
                        "packageId",
                        packageId,
                        "version",
                        version,
                        "type",
                        command.type().apiName(),
                        "archiveSha256",
                        archiveSha256,
                        "sourceType",
                        command.sourceType().name(),
                        "visibility",
                        command.visibility().name(),
                        "builtin",
                        command.builtin())),
                command.traceId(),
                now);

        InstalledPackageRecord record;
        if (command.type() == PackageType.PROVIDER) {
            var installation = new ProviderInstallation(
                    instanceId,
                    packageId,
                    version,
                    manifest.path("schemaVersion").asText(),
                    manifest.path("name").asText(),
                    manifest.path("description").asText(),
                    manifest.path("license").asText(),
                    manifest.path("category").asText(),
                    manifestJson,
                    manifestSha256,
                    storageKey,
                    archiveSha256,
                    content.length,
                    inspection.entryCount(),
                    ValidationStatus.VALID,
                    reportJson,
                    lifecycle,
                    trust,
                    manifest.path("minimumForgeXVersion").asText(),
                    command.actor(),
                    command.visibility(),
                    Json.toJson(capabilityIds(manifest, "capabilities", "id")),
                    now);
            installationPort.install(installation, inspection.files(), source, audit);
            record = installation.toRecord(now);
        } else {
            var installation = new TemplateInstallation(
                    instanceId,
                    packageId,
                    version,
                    manifest.path("schemaVersion").asText(),
                    manifest.path("name").asText(),
                    manifest.path("description").asText(),
                    manifest.path("license").asText(),
                    manifest.path("projectKind").asText(),
                    manifestJson,
                    manifestSha256,
                    storageKey,
                    archiveSha256,
                    content.length,
                    inspection.entryCount(),
                    ValidationStatus.VALID,
                    reportJson,
                    lifecycle,
                    trust,
                    manifest.path("minimumForgeXVersion").asText(),
                    command.actor(),
                    command.visibility(),
                    Json.toJson(capabilityIds(manifest, "providesCapabilities", null)),
                    now);
            installationPort.install(installation, inspection.files(), source, audit);
            record = installation.toRecord(now);
        }
        return new PackageImportResult(record, combined, false, signatureInfo);
    }

    private static boolean isZip(byte[] content) {
        return content.length >= 4
                && content[0] == 'P'
                && content[1] == 'K'
                && content[2] == 0x03
                && content[3] == 0x04;
    }

    private Optional<? extends InstalledPackageRecord> findExisting(
            PackageType type, String packageId, String version) {
        return type == PackageType.PROVIDER
                ? providerRepository.findByPackageIdAndVersion(packageId, version)
                : templateRepository.findByPackageIdAndVersion(packageId, version);
    }

    private static List<String> capabilityIds(JsonNode manifest, String arrayField, String idField) {
        List<String> ids = new java.util.ArrayList<>();
        for (JsonNode item : manifest.path(arrayField)) {
            ids.add(idField == null ? item.asText() : item.path(idField).asText());
        }
        return ids;
    }

    private PackageInvalidException invalid(PackageValidationReport report) {
        return new PackageInvalidException(report);
    }
}

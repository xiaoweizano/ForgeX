package dev.forgex.api.packages;

import dev.forgex.core.packages.CommunityReview;
import dev.forgex.core.packages.InstalledPackageRecord;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.PackageCatalogService;
import dev.forgex.core.packages.PackageImportResult;
import dev.forgex.core.packages.PackageMetadata;
import dev.forgex.core.packages.PackageSignatureInfo;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.PackageVersionView;
import dev.forgex.core.packages.ProviderSummary;
import dev.forgex.core.packages.TemplateSummary;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.CommunityReviewRepository;
import dev.forgex.core.packages.ports.PackageFileRepository;
import dev.forgex.core.validator.ValidationDiagnostic;
import dev.forgex.core.validator.ValidationReportJson;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps core package types to the API DTO shapes from the OpenAPI draft. */
@Component
public class PackageDtoMapper {

    private final PackageFileRepository fileRepository;

    public PackageDtoMapper(PackageFileRepository fileRepository) {
        this.fileRepository = fileRepository;
    }

    public PackageDtos.DiagnosticDto toDto(ValidationDiagnostic diagnostic) {
        return new PackageDtos.DiagnosticDto(
                diagnostic.code(),
                switch (diagnostic.severity()) {
                    case ERROR -> "blocked";
                    case WARNING -> "warning";
                    case INFO -> "info";
                },
                diagnostic.field(),
                diagnostic.message(),
                diagnostic.remediation());
    }

    public List<PackageDtos.DiagnosticDto> diagnostics(InstalledPackageRecord record) {
        return ValidationReportJson.parse(record.validationReportJson()).stream()
                .map(this::toDto)
                .toList();
    }

    public PackageDtos.PackageReportDto toReportDto(PackageImportResult result, PackageType type) {
        InstalledPackageRecord record = result.record();
        List<PackageDtos.DiagnosticDto> diagnostics = result.idempotent()
                ? diagnostics(record)
                : result.report().diagnostics().stream().map(this::toDto).toList();
        return new PackageDtos.PackageReportDto(
                record.instanceId(),
                type.apiName(),
                record.packageId(),
                record.version(),
                record.name(),
                record.schemaVersion(),
                record.validationStatus().name(),
                record.lifecycleStatus().name(),
                record.trustLevel().name(),
                record.visibility().name(),
                record.archiveSha256(),
                files(record),
                record.archiveEntryCount(),
                signatureDto(result.signature()),
                diagnostics,
                record.updatedAt(),
                result.idempotent());
    }

    public PackageDtos.PackageReportDto toReportDto(InstalledPackageRecord record, PackageType type) {
        return new PackageDtos.PackageReportDto(
                record.instanceId(),
                type.apiName(),
                record.packageId(),
                record.version(),
                record.name(),
                record.schemaVersion(),
                record.validationStatus().name(),
                record.lifecycleStatus().name(),
                record.trustLevel().name(),
                record.visibility().name(),
                record.archiveSha256(),
                files(record),
                record.archiveEntryCount(),
                null,
                diagnostics(record),
                record.updatedAt(),
                false);
    }

    private static PackageDtos.SignatureDto signatureDto(PackageSignatureInfo signature) {
        if (signature == null || signature.status() == PackageSignatureInfo.Status.NONE) {
            return null;
        }
        return new PackageDtos.SignatureDto(
                signature.publisherId(),
                signature.keyId(),
                signature.status().name(),
                signature.keyFromRegistry() ? "REGISTRY" : "CONFIG");
    }

    public PackageDtos.PackageSummaryDto toSummaryDto(InstalledPackageRecord record, PackageType type) {
        return new PackageDtos.PackageSummaryDto(
                record.instanceId(),
                type.apiName(),
                record.packageId(),
                record.version(),
                record.validationStatus().name(),
                record.lifecycleStatus().name(),
                record.trustLevel().name(),
                record.visibility().name(),
                record.updatedAt());
    }

    public PackageDtos.TemplateSummaryDto toDto(TemplateSummary summary) {
        return toDto(summary, null);
    }

    public PackageDtos.TemplateSummaryDto toDto(
            TemplateSummary summary, CommunityReviewRepository.RatingStats reviews) {
        return new PackageDtos.TemplateSummaryDto(
                summary.packageId(),
                summary.name(),
                summary.version(),
                summary.description(),
                summary.projectKind(),
                summary.buildSystems(),
                summary.providesCapabilities(),
                summary.lifecycleStatus().name(),
                summary.trustLevel().name(),
                summary.installedVersions(),
                summary.updateAvailable(),
                toDto(summary.metadata()),
                summary.curated(),
                reviews == null ? null : reviews.count(),
                reviews == null ? null : reviews.average());
    }

    public PackageDtos.ProviderSummaryDto toDto(ProviderSummary summary) {
        return toDto(summary, null);
    }

    public PackageDtos.ProviderSummaryDto toDto(
            ProviderSummary summary, CommunityReviewRepository.RatingStats reviews) {
        return new PackageDtos.ProviderSummaryDto(
                summary.packageId(),
                summary.name(),
                summary.version(),
                summary.description(),
                summary.category(),
                summary.capabilities(),
                summary.lifecycleStatus().name(),
                summary.trustLevel().name(),
                summary.installedVersions(),
                summary.updateAvailable(),
                toDto(summary.metadata()),
                summary.curated(),
                reviews == null ? null : reviews.count(),
                reviews == null ? null : reviews.average());
    }

    public PackageDtos.CommunityReviewDto toDto(CommunityReview review) {
        return new PackageDtos.CommunityReviewDto(
                review.id(),
                review.packageType().apiName(),
                review.packageId(),
                review.author(),
                review.rating(),
                review.comment(),
                review.createdAt(),
                review.updatedAt());
    }

    private static PackageDtos.PackageMetadataDto toDto(PackageMetadata metadata) {
        return new PackageDtos.PackageMetadataDto(
                metadata.license(),
                metadata.publisherId(),
                metadata.deprecationStatus(),
                metadata.deprecationMessage(),
                metadata.replacementId(),
                metadata.tags());
    }

    public PackageDtos.PackageVersionDto toDto(PackageVersionView view) {
        return new PackageDtos.PackageVersionDto(
                view.instanceId(),
                view.version(),
                view.validationStatus().name(),
                view.lifecycleStatus().name(),
                view.trustLevel().name(),
                view.visibility().name(),
                view.installedBy(),
                view.compatibility(),
                view.migrations(),
                toDto(view.metadata()),
                view.createdAt());
    }

    public PackageDtos.PackageSubmissionDto toDto(PackageCatalogService.PackageSubmission submission) {
        boolean pendingReview = submission.validationStatus() == ValidationStatus.VALID
                && submission.lifecycleStatus() == LifecycleStatus.DISABLED
                && submission.trustLevel() == TrustLevel.UNTRUSTED;
        return new PackageDtos.PackageSubmissionDto(
                submission.type().apiName(),
                submission.instanceId(),
                submission.packageId(),
                submission.version(),
                submission.name(),
                submission.validationStatus().name(),
                submission.lifecycleStatus().name(),
                submission.trustLevel().name(),
                submission.visibility().name(),
                submission.installedBy(),
                pendingReview ? "PENDING_REVIEW" : "DISABLED",
                submission.createdAt());
    }

    public PackageDtos.PageMeta toPageMeta(int number, int size, long totalItems, int totalPages) {
        return new PackageDtos.PageMeta(number, size, totalItems, totalPages);
    }

    private long files(InstalledPackageRecord record) {
        return fileRepository.findByInstance(record.instanceId()).size();
    }
}

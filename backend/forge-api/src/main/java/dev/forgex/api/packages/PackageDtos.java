package dev.forgex.api.packages;

import java.time.Instant;
import java.util.List;

/** DTOs mirroring the frozen OpenAPI draft for package catalog and lifecycle endpoints. */
public final class PackageDtos {

    private PackageDtos() {}

    public record PageMeta(int number, int size, long totalItems, int totalPages) {}

    public record PageDto<T>(List<T> items, PageMeta page) {}

    /** Discovery metadata derived from the manifest (V2.2): license, publisher, deprecation, tags. */
    public record PackageMetadataDto(
            String license,
            String publisherId,
            String deprecationStatus,
            String deprecationMessage,
            String replacementId,
            List<String> tags) {}

    public record TemplateSummaryDto(
            String id,
            String name,
            String version,
            String description,
            String projectKind,
            List<String> buildSystems,
            List<String> providesCapabilities,
            String lifecycleStatus,
            String trustLevel,
            int installedVersions,
            boolean updateAvailable,
            PackageMetadataDto metadata,
            boolean curated,
            Long reviewCount,
            Double averageRating) {}

    public record ProviderSummaryDto(
            String id,
            String name,
            String version,
            String description,
            String category,
            List<String> capabilities,
            String lifecycleStatus,
            String trustLevel,
            int installedVersions,
            boolean updateAvailable,
            PackageMetadataDto metadata,
            boolean curated,
            Long reviewCount,
            Double averageRating) {}

    /** One community package review (V2.2, ADR-042). */
    public record CommunityReviewDto(
            String id,
            String packageType,
            String packageId,
            String author,
            int rating,
            String comment,
            Instant createdAt,
            Instant updatedAt) {}

    /** Aggregate community rating for one package (count 0 / null average when unreviewed). */
    public record ReviewSummaryDto(long count, Double averageRating) {}

    /** Reviews of one package plus their aggregate rating (V2.2, ADR-042). */
    public record ReviewPageDto(List<CommunityReviewDto> items, ReviewSummaryDto summary) {}

    /** A configured private package registry (V2.2, ADR-043); the stored password is never returned. */
    public record RegistryViewDto(String id, String name, String baseUrl, String username) {}

    /** Pull-one-package request for a private registry (V2.2, ADR-043). */
    public record RegistryImportRequest(String type, String packageId, String version, String archiveSha256) {}

    /** One project family from the compatibility catalog (V3.0, ADR-044). */
    public record ProjectFamilyDto(
            String id,
            String buildSystem,
            String status,
            String templateId,
            String templateVersion,
            List<String> buildCommand) {}

    public record PackageVersionDto(
            String instanceId,
            String version,
            String validationStatus,
            String lifecycleStatus,
            String trustLevel,
            String visibility,
            String installedBy,
            Object compatibility,
            Object migrations,
            PackageMetadataDto metadata,
            Instant createdAt) {}

    public record DiagnosticDto(String code, String severity, String field, String message, String remediation) {}

    public record SignatureDto(String publisherId, String keyId, String status, String keySource) {}

    public record PackageReportDto(
            String instanceId,
            String packageType,
            String id,
            String version,
            String name,
            String schemaVersion,
            String validationStatus,
            String lifecycleStatus,
            String trustLevel,
            String visibility,
            String archiveSha256,
            long fileCount,
            int entryCount,
            SignatureDto signature,
            List<DiagnosticDto> diagnostics,
            Instant importedAt,
            boolean idempotent) {}

    public record PackageSummaryDto(
            String instanceId,
            String packageType,
            String id,
            String version,
            String validationStatus,
            String lifecycleStatus,
            String trustLevel,
            String visibility,
            Instant updatedAt) {}

    /** A private package version owned by the caller (V2.0 private catalog). */
    public record PackageSubmissionDto(
            String packageType,
            String instanceId,
            String id,
            String version,
            String name,
            String validationStatus,
            String lifecycleStatus,
            String trustLevel,
            String visibility,
            String installedBy,
            String reviewState,
            Instant createdAt) {}

    public record PackageActionRequest(String version) {}

    /** Git package import request (ADR-015): repository URL pinned to a full commit SHA. */
    public record GitImportRequest(String type, String repositoryUrl, String commit) {}
}

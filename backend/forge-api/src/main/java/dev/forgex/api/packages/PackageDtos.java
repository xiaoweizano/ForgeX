package dev.forgex.api.packages;

import java.time.Instant;
import java.util.List;

/** DTOs mirroring the frozen OpenAPI draft for package catalog and lifecycle endpoints. */
public final class PackageDtos {

    private PackageDtos() {}

    public record PageMeta(int number, int size, long totalItems, int totalPages) {}

    public record PageDto<T>(List<T> items, PageMeta page) {}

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
            boolean updateAvailable) {}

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
            boolean updateAvailable) {}

    public record PackageVersionDto(
            String instanceId,
            String version,
            String validationStatus,
            String lifecycleStatus,
            String trustLevel,
            Object compatibility,
            Instant createdAt) {}

    public record DiagnosticDto(String code, String severity, String field, String message, String remediation) {}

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
            String archiveSha256,
            long fileCount,
            int entryCount,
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
            Instant updatedAt) {}

    public record PackageActionRequest(String version) {}

    /** Git package import request (ADR-015): repository URL pinned to a full commit SHA. */
    public record GitImportRequest(String type, String repositoryUrl, String commit) {}
}

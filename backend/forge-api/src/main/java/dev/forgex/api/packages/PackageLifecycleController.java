package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.InstalledPackageRecord;
import dev.forgex.core.packages.PackageLifecycleService;
import dev.forgex.core.packages.PackageType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Package lifecycle endpoints. In local mode the operator is the administrator; server mode fails
 * closed until authentication exists (ADR-014, ADR-017).
 */
@RestController
@RequestMapping("/api/v1/packages/{packageType}/{packageId}")
@Tag(name = "Packages")
public class PackageLifecycleController {

    private final PackageLifecycleService lifecycleService;
    private final PackageDtoMapper mapper;

    public PackageLifecycleController(PackageLifecycleService lifecycleService, PackageDtoMapper mapper) {
        this.lifecycleService = lifecycleService;
        this.mapper = mapper;
    }

    @PostMapping("/enable")
    @Operation(summary = "Enable a validated package version")
    public ApiEnvelope<PackageDtos.PackageSummaryDto> enable(
            @PathVariable String packageType,
            @PathVariable String packageId,
            @Valid @RequestBody PackageDtos.PackageActionRequest body,
            HttpServletRequest request) {
        PackageType type = parse(packageType);
        InstalledPackageRecord record =
                lifecycleService.enable(type, packageId, version(body), actor(), TraceContext.from(request));
        return respond(record, type, request);
    }

    @PostMapping("/disable")
    @Operation(summary = "Disable a package version")
    public ApiEnvelope<PackageDtos.PackageSummaryDto> disable(
            @PathVariable String packageType,
            @PathVariable String packageId,
            @Valid @RequestBody PackageDtos.PackageActionRequest body,
            HttpServletRequest request) {
        PackageType type = parse(packageType);
        InstalledPackageRecord record =
                lifecycleService.disable(type, packageId, version(body), actor(), TraceContext.from(request));
        return respond(record, type, request);
    }

    @PostMapping("/rollback")
    @Operation(summary = "Enable a prior valid package version")
    public ApiEnvelope<PackageDtos.PackageSummaryDto> rollback(
            @PathVariable String packageType,
            @PathVariable String packageId,
            @Valid @RequestBody PackageDtos.PackageActionRequest body,
            HttpServletRequest request) {
        PackageType type = parse(packageType);
        InstalledPackageRecord record =
                lifecycleService.rollback(type, packageId, version(body), actor(), TraceContext.from(request));
        return respond(record, type, request);
    }

    @PostMapping("/validate")
    @Operation(summary = "Re-run validation for an installed package version")
    public ApiEnvelope<PackageDtos.PackageReportDto> validate(
            @PathVariable String packageType,
            @PathVariable String packageId,
            @RequestParam String version,
            HttpServletRequest request) {
        PackageType type = parse(packageType);
        InstalledPackageRecord record =
                lifecycleService.revalidate(type, packageId, version, actor(), TraceContext.from(request));
        return ApiEnvelope.ok(mapper.toReportDto(record, type), TraceContext.from(request));
    }

    @DeleteMapping
    @Operation(summary = "Tombstone a package version")
    public ApiEnvelope<Void> delete(
            @PathVariable String packageType,
            @PathVariable String packageId,
            @RequestParam String version,
            HttpServletRequest request) {
        PackageType type = parse(packageType);
        lifecycleService.delete(type, packageId, version, actor(), TraceContext.from(request));
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    private ApiEnvelope<PackageDtos.PackageSummaryDto> respond(
            InstalledPackageRecord record, PackageType type, HttpServletRequest request) {
        return ApiEnvelope.ok(mapper.toSummaryDto(record, type), TraceContext.from(request));
    }

    private static String version(PackageDtos.PackageActionRequest body) {
        String version = body == null ? null : body.version();
        if (version == null || version.isBlank()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A package version is required.");
        }
        return version;
    }

    private static String actor() {
        return "local-operator";
    }

    private static PackageType parse(String value) {
        try {
            return PackageType.parse(value);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(
                    ApiErrorCode.NOT_FOUND, "Unsupported package type; use 'provider' or 'template'.");
        }
    }
}

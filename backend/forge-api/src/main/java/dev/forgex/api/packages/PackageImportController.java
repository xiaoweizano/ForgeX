package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.PackageVisibility;
import dev.forgex.core.packages.git.GitPackageImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Package import endpoints. Imported versions start DISABLED and UNTRUSTED (ADR-014). */
@RestController
@RequestMapping("/api/v1/packages")
@Tag(name = "Packages")
public class PackageImportController {

    private final PackageImportService importService;
    private final GitPackageImportService gitImportService;
    private final PackageDtoMapper mapper;

    public PackageImportController(
            PackageImportService importService, GitPackageImportService gitImportService, PackageDtoMapper mapper) {
        this.importService = importService;
        this.gitImportService = gitImportService;
        this.mapper = mapper;
    }

    @PostMapping("/providers/import")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Import and validate a provider ZIP")
    public ApiEnvelope<PackageDtos.PackageReportDto> importProvider(
            @RequestParam("file") MultipartFile file, HttpServletRequest request) {
        return importPackage(PackageType.PROVIDER, file, request);
    }

    @PostMapping("/templates/import")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Import and validate a template ZIP")
    public ApiEnvelope<PackageDtos.PackageReportDto> importTemplate(
            @RequestParam("file") MultipartFile file, HttpServletRequest request) {
        return importPackage(PackageType.TEMPLATE, file, request);
    }

    @PostMapping(value = "/git-import", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Import a provider or template from a Git repository pinned to a full commit SHA",
            description = "Clones the repository in a constrained subprocess, checks out the pinned commit and runs"
                    + " the same archive/manifest validation as a ZIP upload. Source provenance records the"
                    + " repository URL and commit.")
    public ApiEnvelope<PackageDtos.PackageReportDto> importFromGit(
            @RequestBody PackageDtos.GitImportRequest body, HttpServletRequest request) {
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        PackageType type = parseType(body.type());
        var result = gitImportService.importFromGit(
                type,
                body.repositoryUrl(),
                body.commit(),
                actor(request),
                TraceContext.from(request),
                visibility(request));
        return ApiEnvelope.ok(mapper.toReportDto(result, type), TraceContext.from(request));
    }

    /** The authenticated account in server mode; local mode keeps the legacy operator label. */
    private static String actor(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.username");
        return value == null ? "local-operator" : value.toString();
    }

    /**
     * Member submissions enter the submitter's private catalog (V2.0); administrators and local mode
     * publish straight into the shared organization catalog.
     */
    private static PackageVisibility visibility(HttpServletRequest request) {
        return "MEMBER".equals(request.getAttribute("forgex.auth.role"))
                ? PackageVisibility.PRIVATE
                : PackageVisibility.SHARED;
    }

    private static PackageType parseType(String type) {
        if ("provider".equals(type)) {
            return PackageType.PROVIDER;
        }
        if ("template".equals(type)) {
            return PackageType.TEMPLATE;
        }
        throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "type must be 'provider' or 'template'.");
    }

    private ApiEnvelope<PackageDtos.PackageReportDto> importPackage(
            PackageType type, MultipartFile file, HttpServletRequest request) {
        if (file == null || file.isEmpty()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A non-empty package archive file is required.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (java.io.IOException e) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "The uploaded archive could not be read.");
        }
        ImportCommand command = new ImportCommand(
                type,
                content,
                file.getOriginalFilename(),
                PackageSourceType.UPLOAD,
                null,
                null,
                actor(request),
                TraceContext.from(request),
                false,
                visibility(request));
        var result = importService.importPackage(command);
        return ApiEnvelope.ok(mapper.toReportDto(result, type), TraceContext.from(request));
    }
}

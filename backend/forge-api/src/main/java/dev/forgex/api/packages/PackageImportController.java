package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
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
    private final PackageDtoMapper mapper;

    public PackageImportController(PackageImportService importService, PackageDtoMapper mapper) {
        this.importService = importService;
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
                "local-operator",
                TraceContext.from(request),
                false);
        var result = importService.importPackage(command);
        return ApiEnvelope.ok(mapper.toReportDto(result, type), TraceContext.from(request));
    }
}

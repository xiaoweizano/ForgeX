package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.OfflineCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Offline / air-gapped package catalog bundles (V2.1): administrators export every enabled
 * package version as one deterministic ZIP and import such a bundle into an isolated instance
 * through the regular import pipeline. Exports are administrator-only (the bundle carries package
 * content); imports follow the member submission path.
 */
@RestController
@RequestMapping("/api/v1/packages/offline-catalog")
@Tag(name = "Packages")
public class OfflineCatalogController {

    private final OfflineCatalogService service;

    public OfflineCatalogController(OfflineCatalogService service) {
        this.service = service;
    }

    public record ExportSummary(
            String fileName, String sha256, int packageCount, List<OfflineCatalogService.ExportedPackage> packages) {}

    @GetMapping("/export")
    @Operation(
            summary = "Export the enabled package catalog as an offline bundle (administrator only)",
            description = "One deterministic ZIP with catalog.json plus packages/<type>/<id>/<version>.zip for every"
                    + " enabled, valid, non-tombstoned package version.")
    public ResponseEntity<byte[]> export(HttpServletRequest request) {
        requireAdministrator(request);
        OfflineCatalogService.Bundle bundle = service.exportBundle();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"forgex-offline-catalog.zip\"")
                .header("X-Bundle-SHA256", bundle.sha256())
                .header("X-Package-Count", String.valueOf(bundle.packages().size()))
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(bundle.zip());
    }

    @PostMapping("/import")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Import an offline catalog bundle",
            description = "Imports every archive of the bundle through the regular package pipeline (archive safety,"
                    + " manifest validation, signature and policy checks). Each package keeps its own outcome.")
    public ApiEnvelope<OfflineCatalogService.ImportResult> importBundle(
            @RequestParam("file") MultipartFile file, HttpServletRequest request) {
        if (file == null || file.isEmpty()) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED, "A non-empty offline catalog bundle is required.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (java.io.IOException e) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "The uploaded bundle could not be read.");
        }
        Object username = request.getAttribute("forgex.auth.username");
        String actor = username == null ? "local-operator" : username.toString();
        return ApiEnvelope.ok(
                service.importBundle(content, actor, TraceContext.from(request)), TraceContext.from(request));
    }

    private static void requireAdministrator(HttpServletRequest request) {
        // Local mode has no account identity; the operator is the administrator (ADR-014).
        Object username = request.getAttribute("forgex.auth.username");
        if (username != null && !"ADMIN".equals(request.getAttribute("forgex.auth.role"))) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }
}

package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.PackageImportResult;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.PrivateRegistry.Definition;
import dev.forgex.core.packages.PrivateRegistryImportService;
import dev.forgex.core.packages.PrivateRegistryService;
import dev.forgex.core.packages.RegistryClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Private package registries (V2.2, ADR-043): administrators configure remote ForgeX servers;
 * members browse their listings and pull packages into the normal import pipeline (DISABLED +
 * UNTRUSTED, private submission for members). Configuration changes and imports are audited; the
 * stored registry password is never returned.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Registries")
public class PrivateRegistryController {

    private final PrivateRegistryService registryService;
    private final PrivateRegistryImportService importService;
    private final RegistryClient registryClient;
    private final PackageDtoMapper mapper;

    public PrivateRegistryController(
            PrivateRegistryService registryService,
            PrivateRegistryImportService importService,
            RegistryClient registryClient,
            PackageDtoMapper mapper) {
        this.registryService = registryService;
        this.importService = importService;
        this.registryClient = registryClient;
        this.mapper = mapper;
    }

    @GetMapping("/settings/registries")
    @Operation(
            summary = "List configured private registries",
            description = "Readable by every member (needed to pick a source when importing); only the"
                    + " stored metadata is returned — never the password.")
    public ApiEnvelope<List<PackageDtos.RegistryViewDto>> list(HttpServletRequest request) {
        return ApiEnvelope.ok(
                registryService.list().stream()
                        .map(registry -> new PackageDtos.RegistryViewDto(
                                registry.id(), registry.name(), registry.baseUrl(), registry.username()))
                        .toList(),
                TraceContext.from(request));
    }

    @PutMapping("/settings/registries/{registryId}")
    @Operation(
            summary = "Create or replace a private registry configuration (administrator only)",
            description = "baseUrl must be an https URL (loopback http allowed) without credentials, query"
                    + " or fragment; the account must exist on the remote server.")
    public ApiEnvelope<PackageDtos.RegistryViewDto> save(
            @PathVariable String registryId,
            @RequestBody(required = false) Definition body,
            HttpServletRequest request) {
        requireAdministrator(request);
        var registry = registryService.save(registryId, body, actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(
                new PackageDtos.RegistryViewDto(
                        registry.id(), registry.name(), registry.baseUrl(), registry.username()),
                TraceContext.from(request));
    }

    @DeleteMapping("/settings/registries/{registryId}")
    @Operation(summary = "Remove a private registry configuration (administrator only)")
    public ApiEnvelope<Void> delete(@PathVariable String registryId, HttpServletRequest request) {
        requireAdministrator(request);
        if (!registryService.delete(registryId, actor(request), TraceContext.from(request))) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No registry is configured with that id.");
        }
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    @GetMapping("/registries/{registryId}/packages")
    @Operation(
            summary = "List the packages a registry offers",
            description = "Proxied server-side: ForgeX logs in on the remote server with the configured"
                    + " account and returns its enabled shared catalog.")
    public ApiEnvelope<List<RegistryClient.RegistryPackage>> remotePackages(
            @PathVariable String registryId, HttpServletRequest request) {
        var registry = requireRegistry(registryId);
        return ApiEnvelope.ok(registryClient.listPackages(registry), TraceContext.from(request));
    }

    @PostMapping("/registries/{registryId}/import")
    @Operation(
            summary = "Pull one package version from a registry into this server",
            description = "Downloads the archive (verifying the optional pinned checksum) and runs the"
                    + " standard import validation. The version arrives DISABLED and UNTRUSTED —"
                    + " members receive it as a private submission awaiting review.")
    public ApiEnvelope<PackageDtos.PackageReportDto> importFromRegistry(
            @PathVariable String registryId,
            @RequestBody(required = false) PackageDtos.RegistryImportRequest body,
            HttpServletRequest request) {
        if (body == null || body.type() == null || body.packageId() == null || body.version() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "type, packageId and version are required.");
        }
        PackageType type = switch (body.type()) {
            case "provider" -> PackageType.PROVIDER;
            case "template" -> PackageType.TEMPLATE;
            default ->
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "type must be 'provider' or 'template'.");
        };
        PackageImportResult result = importService.importFromRegistry(
                registryId,
                type,
                body.packageId(),
                body.version(),
                body.archiveSha256(),
                actor(request),
                TraceContext.from(request),
                visibility(request));
        return ApiEnvelope.ok(mapper.toReportDto(result, type), TraceContext.from(request));
    }

    private dev.forgex.core.packages.PrivateRegistry requireRegistry(String registryId) {
        return registryService
                .find(registryId)
                .orElseThrow(
                        () -> new ForgeXException(ApiErrorCode.NOT_FOUND, "No registry is configured with that id."));
    }

    private static void requireAdministrator(HttpServletRequest request) {
        // Local mode has no account identity; the operator is the administrator (ADR-014).
        Object username = request.getAttribute("forgex.auth.username");
        if (username != null && !"ADMIN".equals(request.getAttribute("forgex.auth.role"))) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }

    private static String actor(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.username");
        return value == null ? "local-operator" : value.toString();
    }

    /** Member pulls enter the submitter's private catalog (V2.0), mirroring ZIP/Git imports. */
    private static dev.forgex.core.packages.PackageVisibility visibility(HttpServletRequest request) {
        return "MEMBER".equals(request.getAttribute("forgex.auth.role"))
                ? dev.forgex.core.packages.PackageVisibility.PRIVATE
                : dev.forgex.core.packages.PackageVisibility.SHARED;
    }
}

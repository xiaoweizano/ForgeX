package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.RegistryServingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serving side of a private package registry (V2.2, ADR-043): lets peer ForgeX servers list this
 * organization's enabled shared packages and pull their archives after a normal session login.
 * Private submissions are never exposed, and archives are served only for ENABLED versions.
 */
@RestController
@RequestMapping("/api/v1/registry")
@Tag(name = "Registry")
public class RegistryController {

    private final RegistryServingService servingService;

    public RegistryController(RegistryServingService servingService) {
        this.servingService = servingService;
    }

    @GetMapping("/packages")
    @Operation(
            summary = "List packages offered by this server as a registry",
            description = "Every ENABLED shared provider/template version with its archive checksum,"
                    + " so peer servers can pin what they pull. Requires a normal account session.")
    public ApiEnvelope<List<dev.forgex.core.packages.RegistryClient.RegistryPackage>> packages(
            HttpServletRequest request) {
        return ApiEnvelope.ok(servingService.listSharedEnabled(), TraceContext.from(request));
    }

    @GetMapping("/providers/{packageId}/versions/{version}/archive")
    @Operation(summary = "Download one enabled shared provider archive (registry consumers)")
    public ResponseEntity<byte[]> providerArchive(@PathVariable String packageId, @PathVariable String version) {
        return archive(PackageType.PROVIDER, packageId, version);
    }

    @GetMapping("/templates/{packageId}/versions/{version}/archive")
    @Operation(summary = "Download one enabled shared template archive (registry consumers)")
    public ResponseEntity<byte[]> templateArchive(@PathVariable String packageId, @PathVariable String version) {
        return archive(PackageType.TEMPLATE, packageId, version);
    }

    private ResponseEntity<byte[]> archive(PackageType type, String packageId, String version) {
        byte[] archive = servingService.archive(type, packageId, version);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(
                        "Content-Disposition",
                        "attachment; filename=\"" + type.apiName() + "-" + packageId + "-" + version + ".zip\"")
                .body(archive);
    }
}

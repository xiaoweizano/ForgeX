package dev.forgex.api.packages;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.core.packages.PackageSchemaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves JSON Schema documents bundled in installed packages for wizard configuration forms. The
 * response body carries the schema document plus the package coordinates it came from; schemas are
 * data, never executable (ADR-013).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Catalog")
public class PackageSchemaController {

    private static final Pattern PACKAGE_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+$");

    private final PackageSchemaService schemaService;

    public PackageSchemaController(PackageSchemaService schemaService) {
        this.schemaService = schemaService;
    }

    public record PackageSchemaDto(String packageId, String version, String manifestField, JsonNode schema) {}

    @GetMapping("/providers/{providerId}/configuration-schema")
    @Operation(summary = "Get the configuration schema of the enabled provider version")
    public ApiEnvelope<PackageSchemaDto> providerConfigurationSchema(
            @PathVariable String providerId, HttpServletRequest request) {
        requireValidPackageId(providerId);
        PackageSchemaService.PackageSchema schema = schemaService.providerConfigurationSchema(providerId);
        return ApiEnvelope.ok(toDto(schema), TraceContext.from(request));
    }

    @GetMapping("/templates/{templateId}/parameters-schema")
    @Operation(summary = "Get the parameter schema of the enabled template version")
    public ApiEnvelope<PackageSchemaDto> templateParametersSchema(
            @PathVariable String templateId, HttpServletRequest request) {
        requireValidPackageId(templateId);
        PackageSchemaService.PackageSchema schema = schemaService.templateParametersSchema(templateId);
        return ApiEnvelope.ok(toDto(schema), TraceContext.from(request));
    }

    private static PackageSchemaDto toDto(PackageSchemaService.PackageSchema schema) {
        return new PackageSchemaDto(schema.packageId(), schema.version(), schema.manifestField(), schema.schema());
    }

    private static void requireValidPackageId(String packageId) {
        if (!PACKAGE_ID_PATTERN.matcher(packageId).matches()) {
            throw new dev.forgex.common.error.ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.NOT_FOUND, "No installed package with that id.");
        }
    }
}

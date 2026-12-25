package dev.forgex.api.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.CompatibilityCatalog;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.Json;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Active compatibility catalog endpoint. Serves pins, licenses and verification status only. */
@RestController
@RequestMapping("/api/v1/compatibility")
@Tag(name = "Catalog")
public class CompatibilityController {

    private final CompatibilityCatalogRepository compatibilityRepository;

    public CompatibilityController(CompatibilityCatalogRepository compatibilityRepository) {
        this.compatibilityRepository = compatibilityRepository;
    }

    @GetMapping
    @Operation(summary = "Active compatibility catalog")
    public ApiEnvelope<JsonNode> get(HttpServletRequest request) {
        JsonNode content = compatibilityRepository
                .findActive()
                .map(stored -> withBuildSystemPins(Json.parseJson(stored.contentJson())))
                .orElseGet(() -> Json.mapper().createObjectNode());
        return ApiEnvelope.ok(content, TraceContext.from(request));
    }

    /**
     * Adds the server-derived {@code platform.buildSystemPins} lookup (V3.5, ADR-049) keyed by
     * build system so wizard hints come from catalog data rather than Maven-only assumptions.
     */
    private static JsonNode withBuildSystemPins(JsonNode content) {
        if (!content.isObject()) {
            return content;
        }
        CompatibilityCatalog catalog = CatalogParsers.parseCompatibility(content);
        ObjectNode copy = ((ObjectNode) content).deepCopy();
        ObjectNode platform =
                copy.get("platform") instanceof ObjectNode existing ? existing : copy.putObject("platform");
        ObjectNode pins = platform.putObject("buildSystemPins");
        catalog.buildSystemPins().forEach((system, pin) -> {
            ObjectNode node = pins.putObject(system);
            ArrayNode supported = node.putArray("supported");
            pin.supported().forEach(supported::add);
            ArrayNode tested = node.putArray("tested");
            pin.tested().forEach(tested::add);
        });
        return copy;
    }

    /**
     * Project families derived from the active compatibility catalog (V3.0, ADR-044): the
     * authoritative kind list for wizards and catalog filters — UI-side lists are hints only.
     */
    @GetMapping("/project-families")
    @Operation(
            summary = "Project families of the active compatibility catalog",
            description = "One entry per project family with its build system, verification status and"
                    + " catalog-driven build command. The backend catalog is authoritative; frontend"
                    + " kind lists are non-binding hints.")
    public ApiEnvelope<List<dev.forgex.api.packages.PackageDtos.ProjectFamilyDto>> projectFamilies(
            HttpServletRequest request) {
        List<dev.forgex.api.packages.PackageDtos.ProjectFamilyDto> families =
                compatibilityRepository.findActive().stream()
                        .map(stored -> CatalogParsers.parseCompatibility(Json.parseJson(stored.contentJson())))
                        .flatMap(catalog -> catalog.projectFamilies().values().stream())
                        .map(family -> new dev.forgex.api.packages.PackageDtos.ProjectFamilyDto(
                                family.id(),
                                family.buildSystem(),
                                family.status(),
                                family.templateId(),
                                family.templateVersion(),
                                family.buildCommand().orElse(List.of())))
                        .sorted(java.util.Comparator.comparing(
                                dev.forgex.api.packages.PackageDtos.ProjectFamilyDto::id))
                        .toList();
        return ApiEnvelope.ok(families, TraceContext.from(request));
    }
}

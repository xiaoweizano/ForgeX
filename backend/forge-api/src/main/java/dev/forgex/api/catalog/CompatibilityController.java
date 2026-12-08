package dev.forgex.api.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.Json;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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
                .map(stored -> Json.parseJson(stored.contentJson()))
                .orElseGet(() -> Json.mapper().createObjectNode());
        return ApiEnvelope.ok(content, TraceContext.from(request));
    }
}

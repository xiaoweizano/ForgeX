package dev.forgex.api.assistant;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.assistant.AiEndpoint;
import dev.forgex.core.assistant.AiEndpointService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI endpoint configuration (V3.1, ADR-045): administrators configure OpenAI-compatible
 * endpoints; the API key is stored and never returned. Changes are audited. Without an endpoint
 * the assistant stays off.
 */
@RestController
@RequestMapping("/api/v1/settings/ai-endpoints")
@Tag(name = "Settings")
public class AiEndpointController {

    private final AiEndpointService endpointService;

    public AiEndpointController(AiEndpointService endpointService) {
        this.endpointService = endpointService;
    }

    @GetMapping
    @Operation(summary = "List configured AI endpoints (metadata only, never the API key)")
    public ApiEnvelope<List<AiEndpointView>> list(HttpServletRequest request) {
        return ApiEnvelope.ok(
                endpointService.list().stream()
                        .map(endpoint -> new AiEndpointView(
                                endpoint.id(),
                                endpoint.name(),
                                endpoint.baseUrl(),
                                endpoint.model(),
                                endpoint.promptVersion()))
                        .toList(),
                TraceContext.from(request));
    }

    @PutMapping("/{endpointId}")
    @Operation(
            summary = "Create or replace an AI endpoint configuration (administrator only)",
            description = "baseUrl must be an https URL (loopback http allowed) without credentials, query or"
                    + " fragment; the model is an OpenAI-compatible chat model name.")
    public ApiEnvelope<AiEndpointView> save(
            @PathVariable String endpointId,
            @RequestBody(required = false) AiEndpoint.Definition body,
            HttpServletRequest request) {
        requireAdministrator(request);
        var endpoint = endpointService.save(endpointId, body, actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(
                new AiEndpointView(
                        endpoint.id(), endpoint.name(), endpoint.baseUrl(), endpoint.model(), endpoint.promptVersion()),
                TraceContext.from(request));
    }

    @DeleteMapping("/{endpointId}")
    @Operation(summary = "Remove an AI endpoint configuration (administrator only)")
    public ApiEnvelope<Void> delete(@PathVariable String endpointId, HttpServletRequest request) {
        requireAdministrator(request);
        if (!endpointService.delete(endpointId, actor(request), TraceContext.from(request))) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No AI endpoint is configured with that id.");
        }
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    /** A configured AI endpoint without secrets. */
    public record AiEndpointView(String id, String name, String baseUrl, String model, String promptVersion) {}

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
}

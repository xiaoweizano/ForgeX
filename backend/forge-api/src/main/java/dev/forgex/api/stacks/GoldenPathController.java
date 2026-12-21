package dev.forgex.api.stacks;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.stacks.GoldenPath;
import dev.forgex.core.stacks.GoldenPathService;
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
 * Approved technology stacks / golden paths (V2.1). Members browse and apply stacks (the wizard
 * pre-fills from them); only administrators create, replace or delete them. The resolver stays
 * authoritative when a project is generated from a stack.
 */
@RestController
@RequestMapping("/api/v1/stacks")
@Tag(name = "Stacks")
public class GoldenPathController {

    private final GoldenPathService service;

    public GoldenPathController(GoldenPathService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List approved technology stacks (golden paths)")
    public ApiEnvelope<List<GoldenPath>> list(HttpServletRequest request) {
        return ApiEnvelope.ok(service.list(), TraceContext.from(request));
    }

    @GetMapping("/{stackId}")
    @Operation(summary = "Get one approved technology stack")
    public ApiEnvelope<GoldenPath> get(@PathVariable String stackId, HttpServletRequest request) {
        return ApiEnvelope.ok(
                service.find(stackId)
                        .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "No golden path with that id.")),
                TraceContext.from(request));
    }

    @PutMapping("/{stackId}")
    @Operation(
            summary = "Create or replace an approved technology stack (administrator only)",
            description = "The template and every provider must be installed, every capability must exist in the"
                    + " catalog and be implemented by its provider, and every version range must parse.")
    public ApiEnvelope<GoldenPath> save(
            @PathVariable String stackId,
            @RequestBody(required = false) GoldenPath.Definition body,
            HttpServletRequest request) {
        requireAdministrator(request);
        GoldenPath saved = service.save(stackId, body, actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(saved, TraceContext.from(request));
    }

    @DeleteMapping("/{stackId}")
    @Operation(summary = "Delete an approved technology stack (administrator only)")
    public ApiEnvelope<Void> delete(@PathVariable String stackId, HttpServletRequest request) {
        requireAdministrator(request);
        if (!service.delete(stackId, actor(request), TraceContext.from(request))) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No golden path with that id.");
        }
        return ApiEnvelope.ok(null, TraceContext.from(request));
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
}

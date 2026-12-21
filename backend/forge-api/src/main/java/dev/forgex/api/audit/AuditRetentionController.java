package dev.forgex.api.audit;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditRetentionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Audit retention (V2.1): administrators configure how long audit events are kept (or keep them
 * forever) and can trigger a purge run; the scheduled sweeper enforces the same window. Purging is
 * the only sanctioned deletion path for the otherwise append-only audit log.
 */
@RestController
@RequestMapping("/api/v1/settings/audit-retention")
@Tag(name = "Settings")
public class AuditRetentionController {

    private final AuditRetentionService service;

    public AuditRetentionController(AuditRetentionService service) {
        this.service = service;
    }

    public record PolicyDto(Integer retentionDays) {}

    public record UpdateRequest(Integer retentionDays) {}

    @GetMapping
    @Operation(summary = "Read the audit retention policy")
    public ApiEnvelope<PolicyDto> get(HttpServletRequest request) {
        return ApiEnvelope.ok(toDto(service.current()), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Set or clear the audit retention policy (administrator only)",
            description = "retentionDays between 1 and 3650 keeps events for that many days; null keeps them forever.")
    public ApiEnvelope<PolicyDto> update(
            @RequestBody(required = false) UpdateRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        return ApiEnvelope.ok(
                toDto(service.configure(body.retentionDays(), actor(request), TraceContext.from(request))),
                TraceContext.from(request));
    }

    @PostMapping("/run")
    @Operation(summary = "Purge audit events older than the retention window (administrator only)")
    public ApiEnvelope<AuditRetentionService.PurgeResult> run(HttpServletRequest request) {
        requireAdministrator(request);
        return ApiEnvelope.ok(
                service.purgeExpired(actor(request), TraceContext.from(request)), TraceContext.from(request));
    }

    private static PolicyDto toDto(AuditRetentionService.Policy policy) {
        return new PolicyDto(policy.retentionDays());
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

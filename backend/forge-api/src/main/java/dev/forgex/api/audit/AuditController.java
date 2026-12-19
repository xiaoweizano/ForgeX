package dev.forgex.api.audit;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Audit log read API (V2.0). Administrator-only (enforced by the server-mode authorization
 * filter): newest events first, with a free-text query over event type, actor, subject and trace
 * id plus exact event-type and actor filters.
 */
@RestController
@RequestMapping("/api/v1/audit")
@Tag(name = "Audit")
public class AuditController {

    private final AuditEventRepository auditRepository;

    public AuditController(AuditEventRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    public record AuditEventDto(
            String id,
            String eventType,
            String actor,
            String subjectType,
            String subjectId,
            String details,
            String traceId,
            String occurredAt) {}

    public record PageMetaDto(int number, int size, long totalItems, int totalPages) {}

    public record AuditPageDto(List<AuditEventDto> items, PageMetaDto page) {}

    @GetMapping
    @Operation(summary = "List audit events (administrator only)")
    public ApiEnvelope<AuditPageDto> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String actor,
            HttpServletRequest request) {
        requireAdmin(request);
        PageRequest pageRequest;
        try {
            pageRequest = new PageRequest(page, size);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Page must be >= 1 and size between 1 and 200.");
        }
        Page<AuditEvent> result = auditRepository.list(pageRequest, q, eventType, actor);
        List<AuditEventDto> items =
                result.items().stream().map(AuditController::toDto).toList();
        return ApiEnvelope.ok(
                new AuditPageDto(
                        items,
                        new PageMetaDto(result.number(), result.size(), result.totalItems(), result.totalPages())),
                TraceContext.from(request));
    }

    private static void requireAdmin(HttpServletRequest request) {
        if (!"ADMIN".equals(request.getAttribute("forgex.auth.role"))) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }

    private static AuditEventDto toDto(AuditEvent event) {
        return new AuditEventDto(
                event.id(),
                event.eventType(),
                event.actor(),
                event.subjectType(),
                event.subjectId(),
                event.detailsJson(),
                event.traceId(),
                event.occurredAt().toString());
    }
}

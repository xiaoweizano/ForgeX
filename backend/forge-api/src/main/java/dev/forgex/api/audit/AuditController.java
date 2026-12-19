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

    private static final int EXPORT_PAGE_SIZE = 200;
    private static final int EXPORT_MAX_EVENTS = 10_000;

    /**
     * Exports the filtered audit events as CSV ({@code format=csv}) or a JSON array
     * ({@code format=json}); newest first, capped at 10 000 events per export.
     */
    @GetMapping("/export")
    @Operation(summary = "Export audit events as CSV or JSON (administrator only)")
    public org.springframework.http.ResponseEntity<byte[]> export(
            @RequestParam(defaultValue = "csv") String format,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String actor,
            HttpServletRequest request) {
        requireAdmin(request);
        String normalized = format == null ? "csv" : format.strip().toLowerCase(java.util.Locale.ROOT);
        if (!normalized.equals("csv") && !normalized.equals("json")) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "format must be 'csv' or 'json'.");
        }
        java.util.List<AuditEvent> collected = new java.util.ArrayList<>();
        int pageNumber = 1;
        while (collected.size() < EXPORT_MAX_EVENTS) {
            Page<AuditEvent> page =
                    auditRepository.list(new PageRequest(pageNumber, EXPORT_PAGE_SIZE), q, eventType, actor);
            collected.addAll(page.items());
            if (pageNumber >= page.totalPages()) {
                break;
            }
            pageNumber++;
        }
        if (collected.size() > EXPORT_MAX_EVENTS) {
            collected = new java.util.ArrayList<>(collected.subList(0, EXPORT_MAX_EVENTS));
        }
        byte[] body;
        String contentType;
        String filename;
        if (normalized.equals("json")) {
            body = writeJson(collected);
            contentType = org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
            filename = "forgex-audit.json";
        } else {
            body = AuditCsv.render(collected);
            contentType = "text/csv";
            filename = "forgex-audit.csv";
        }
        String disposition = org.springframework.http.ContentDisposition.attachment()
                .filename(filename)
                .build()
                .toString();
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, disposition)
                .contentType(org.springframework.http.MediaType.parseMediaType(contentType))
                .body(body);
    }

    private static byte[] writeJson(java.util.List<AuditEvent> events) {
        var mapper = dev.forgex.core.packages.Json.mapper();
        var array = mapper.createArrayNode();
        for (AuditEvent event : events) {
            var node = array.addObject();
            node.put("id", event.id());
            node.put("eventType", event.eventType());
            node.put("actor", event.actor());
            node.put("subjectType", event.subjectType());
            node.put("subjectId", event.subjectId());
            node.put("details", event.detailsJson());
            node.put("traceId", event.traceId());
            node.put("occurredAt", event.occurredAt().toString());
        }
        try {
            return mapper.writeValueAsBytes(array);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "Could not serialize the audit export.", e);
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

package dev.forgex.core.audit;

/** Append-only audit port. Implementations must never update or delete events. */
public interface AuditEventRepository {

    void append(AuditEvent event);

    /**
     * Page of audit events, newest first (V2.0 audit log). {@code q} matches event type, actor,
     * subject and trace id case-insensitively; {@code eventType} and {@code actor} are exact filters.
     * Null or blank filters are ignored.
     */
    dev.forgex.core.shared.Page<AuditEvent> list(
            dev.forgex.core.shared.PageRequest request, String q, String eventType, String actor);
}

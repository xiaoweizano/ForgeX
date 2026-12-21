package dev.forgex.core.audit;

import java.time.Instant;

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

    /**
     * Deletes every event that occurred strictly before {@code cutoff} (V2.1 audit retention; the
     * only sanctioned deletion path — events are otherwise append-only). Returns the number removed.
     */
    int deleteOlderThan(Instant cutoff);
}

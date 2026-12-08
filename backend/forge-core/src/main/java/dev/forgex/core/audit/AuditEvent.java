package dev.forgex.core.audit;

import java.time.Instant;
import java.util.Objects;

/**
 * Append-only audit record for security- and administration-relevant actions.
 *
 * <p>{@code detailsJson} must never contain secrets, tokens or authentication headers.
 */
public record AuditEvent(
        String id,
        String eventType,
        String actor,
        String subjectType,
        String subjectId,
        String detailsJson,
        String traceId,
        Instant occurredAt) {

    public AuditEvent {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(subjectType, "subjectType");
        Objects.requireNonNull(subjectId, "subjectId");
        Objects.requireNonNull(detailsJson, "detailsJson");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (traceId != null && traceId.isBlank()) {
            traceId = null;
        }
    }
}

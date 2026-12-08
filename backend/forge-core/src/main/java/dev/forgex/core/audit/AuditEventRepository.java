package dev.forgex.core.audit;

/** Append-only audit port. Implementations must never update or delete events. */
public interface AuditEventRepository {

    void append(AuditEvent event);
}

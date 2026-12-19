package dev.forgex.api.audit;

import dev.forgex.core.audit.AuditEvent;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Renders audit events as RFC 4180 CSV (header row + one line per event). Fields containing a
 * comma, quote, CR or LF are quoted with doubled quotes; a leading formula character is neutralized
 * so spreadsheet applications do not interpret event details as formulas.
 */
final class AuditCsv {

    private static final List<String> COLUMNS =
            List.of("occurred_at", "event_type", "actor", "subject_type", "subject_id", "trace_id", "details");

    private AuditCsv() {}

    static byte[] render(List<AuditEvent> events) {
        var builder = new StringBuilder();
        builder.append(String.join(",", COLUMNS)).append('\n');
        for (AuditEvent event : events) {
            builder.append(field(event.occurredAt().toString()))
                    .append(',')
                    .append(field(event.eventType()))
                    .append(',')
                    .append(field(event.actor()))
                    .append(',')
                    .append(field(event.subjectType()))
                    .append(',')
                    .append(field(event.subjectId()))
                    .append(',')
                    .append(field(event.traceId()))
                    .append(',')
                    .append(field(event.detailsJson()))
                    .append('\n');
        }
        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String field(String value) {
        if (value == null) {
            return "";
        }
        String safe = value;
        if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        boolean needsQuoting = safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r");
        return needsQuoting ? "\"" + safe.replace("\"", "\"\"") + "\"" : safe;
    }
}

package dev.forgex.api.audit;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.audit.AuditEvent;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** RFC 4180 escaping and spreadsheet-formula neutralization for the audit CSV export. */
class AuditCsvTest {

    @Test
    void rendersHeaderAndRowsWithRfc4180Escaping() {
        AuditEvent event = new AuditEvent(
                "E1",
                "user.create",
                "admin",
                "user",
                "alice",
                "{\"user\":\"alice\",\"note\":\"a,b\"}",
                "trace-1",
                Instant.parse("2026-12-19T10:00:00Z"));

        String csv = new String(AuditCsv.render(List.of(event)), StandardCharsets.UTF_8);

        assertThat(csv)
                .startsWith("occurred_at,event_type,actor,subject_type,subject_id,trace_id,details\n")
                .contains("2026-12-19T10:00:00Z,user.create,admin,user,alice,trace-1,")
                .contains("\"{\"\"user\"\":\"\"alice\"\",\"\"note\"\":\"\"a,b\"\"}\"");
    }

    @Test
    void neutralizesFormulaCharactersAndQuotesNewlines() {
        AuditEvent event = new AuditEvent(
                "E2",
                "=HYPERLINK(\"x\")",
                "-actor",
                "security",
                "s1",
                "{}",
                "line1\nline2",
                Instant.parse("2026-12-19T10:00:00Z"));

        String csv = new String(AuditCsv.render(List.of(event)), StandardCharsets.UTF_8);

        assertThat(csv).contains("'=HYPERLINK(\"\"x\"\")\"");
        assertThat(csv).contains("'-actor");
        assertThat(csv).contains("\"line1\nline2\"");
    }
}

package dev.forgex.core.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.1 audit retention: policy configuration and cutoff-based purging. */
class AuditRetentionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final Map<String, String> settings = new HashMap<>();
    private final List<AuditEvent> events = new ArrayList<>();
    private AuditRetentionService service;

    @BeforeEach
    void setUp() {
        events.add(new AuditEvent(
                "OLD1", "generation.completed", "alice", "job", "J1", "{}", null, NOW.minusSeconds(40L * 86_400)));
        events.add(new AuditEvent(
                "OLD2", "generation.completed", "alice", "job", "J2", "{}", null, NOW.minusSeconds(31L * 86_400)));
        events.add(new AuditEvent(
                "NEW1", "generation.completed", "alice", "job", "J3", "{}", null, NOW.minusSeconds(2L * 86_400)));
        service = new AuditRetentionService(
                new AuditEventRepository() {
                    @Override
                    public void append(AuditEvent event) {
                        events.add(event);
                    }

                    @Override
                    public dev.forgex.core.shared.Page<AuditEvent> list(
                            dev.forgex.core.shared.PageRequest request, String q, String eventType, String actor) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public int deleteOlderThan(Instant cutoff) {
                        int before = events.size();
                        events.removeIf(event -> event.occurredAt().isBefore(cutoff));
                        return before - events.size();
                    }
                },
                new PlatformSettingRepository() {
                    @Override
                    public Map<String, String> findAll() {
                        return Map.copyOf(settings);
                    }

                    @Override
                    public void put(String key, String value) {
                        settings.put(key, value);
                    }

                    @Override
                    public void delete(String key) {
                        settings.remove(key);
                    }
                },
                () -> "01RETENTION0000000000000001",
                CLOCK);
    }

    @Test
    void defaultsToKeepForeverAndPurgeIsANoOp() {
        assertThat(service.current().retentionDays()).isNull();

        AuditRetentionService.PurgeResult result = service.purgeScheduled();

        assertThat(result.configured()).isFalse();
        assertThat(result.deleted()).isZero();
        assertThat(events).hasSize(3);
    }

    @Test
    void configureStoresTheWindowAndAuditsIt() {
        AuditRetentionService.Policy policy = service.configure(30, "admin", "trace-1");

        assertThat(policy.retentionDays()).isEqualTo(30);
        assertThat(settings).containsEntry("audit.retention-days", "30");
        assertThat(service.current().retentionDays()).isEqualTo(30);
        assertThat(events).last().satisfies(event -> {
            assertThat(event.eventType()).isEqualTo("settings.audit-retention");
            assertThat(event.actor()).isEqualTo("admin");
        });

        assertThat(service.configure(null, "admin", "trace-2").retentionDays()).isNull();
        assertThat(settings).doesNotContainKey("audit.retention-days");
    }

    @Test
    void rejectsOutOfRangeWindows() {
        assertThatThrownBy(() -> service.configure(0, "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("retentionDays");
        assertThatThrownBy(() -> service.configure(AuditRetentionService.MAX_DAYS + 1, "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("retentionDays");
        assertThat(settings).isEmpty();
    }

    @Test
    void purgeRemovesEventsOlderThanTheCutoffAndAuditsTheRun() {
        service.configure(30, "admin", null);

        AuditRetentionService.PurgeResult result = service.purgeExpired("admin", "trace-3");

        assertThat(result.configured()).isTrue();
        assertThat(result.retentionDays()).isEqualTo(30);
        assertThat(result.cutoff()).isEqualTo(NOW.minusSeconds(30L * 86_400));
        assertThat(result.deleted()).isEqualTo(2);
        assertThat(events)
                .extracting(AuditEvent::id)
                .doesNotContain("OLD1", "OLD2")
                .contains("NEW1");
        assertThat(events).last().satisfies(event -> {
            assertThat(event.eventType()).isEqualTo("audit.retention.purge");
            assertThat(event.detailsJson()).contains("\"deleted\":2");
            assertThat(event.traceId()).isEqualTo("trace-3");
        });
    }

    @Test
    void scheduledPurgeStaysSilentWhenNothingWasRemoved() {
        service.configure(30, "admin", null);
        service.purgeExpired("admin", null);
        events.clear();

        AuditRetentionService.PurgeResult clean = service.purgeScheduled();
        assertThat(clean.deleted()).isZero();
        assertThat(events).isEmpty();

        events.add(new AuditEvent("OLD3", "x", "a", "s", "id", "{}", null, NOW.minusSeconds(60L * 86_400)));
        AuditRetentionService.PurgeResult dirty = service.purgeScheduled();
        assertThat(dirty.deleted()).isEqualTo(1);
        assertThat(events).extracting(AuditEvent::eventType).containsExactly("audit.retention.purge");
    }

    @Test
    void malformedStoredSettingIsTreatedAsKeepForever() {
        settings.put("audit.retention-days", "not-a-number");
        assertThat(service.current().retentionDays()).isNull();

        settings.put("audit.retention-days", "0");
        assertThat(service.current().retentionDays()).isNull();
    }
}

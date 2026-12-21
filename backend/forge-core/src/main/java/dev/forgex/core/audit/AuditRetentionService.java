package dev.forgex.core.audit;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.packages.Json;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Audit retention (V2.1): administrators may configure how many days audit events are kept; the
 * configured policy is enforced by a scheduled purge and by an explicit administrator "run now"
 * action. Without a configured retention the audit log stays append-only forever (V1 default,
 * ADR-018).
 */
public class AuditRetentionService {

    public static final String RETENTION_KEY = "audit.retention-days";
    public static final int MAX_DAYS = 3650;

    private final AuditEventRepository auditRepository;
    private final PlatformSettingRepository settingRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public AuditRetentionService(
            AuditEventRepository auditRepository,
            PlatformSettingRepository settingRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.auditRepository = auditRepository;
        this.settingRepository = settingRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** Current retention policy; {@code retentionDays == null} means events are kept forever. */
    public record Policy(Integer retentionDays) {}

    /** Outcome of one purge run. */
    public record PurgeResult(boolean configured, Integer retentionDays, Instant cutoff, int deleted) {}

    public Policy current() {
        String stored = settingRepository.findAll().get(RETENTION_KEY);
        if (stored == null || stored.isBlank()) {
            return new Policy(null);
        }
        try {
            int days = Integer.parseInt(stored.strip());
            return days < 1 || days > MAX_DAYS ? new Policy(null) : new Policy(days);
        } catch (NumberFormatException e) {
            return new Policy(null);
        }
    }

    /** Sets the retention window (days) or clears it with {@code null}; audited. */
    public Policy configure(Integer retentionDays, String actor, String traceId) {
        if (retentionDays != null && (retentionDays < 1 || retentionDays > MAX_DAYS)) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED,
                    "retentionDays must be between 1 and " + MAX_DAYS + ", or null to keep events forever.");
        }
        if (retentionDays == null) {
            settingRepository.delete(RETENTION_KEY);
        } else {
            settingRepository.put(RETENTION_KEY, String.valueOf(retentionDays));
        }
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.audit-retention",
                actor == null || actor.isBlank() ? "system" : actor,
                "settings",
                "audit-retention",
                Json.toJson(Map.of("retentionDays", retentionDays == null ? "keep-forever" : retentionDays)),
                traceId,
                clock.instant()));
        return current();
    }

    /** Administrator "run now": purges events older than the configured window and audits the run. */
    public PurgeResult purgeExpired(String actor, String traceId) {
        return purge(actor, traceId, true);
    }

    /** Scheduled purge: silent when nothing was removed. */
    public PurgeResult purgeScheduled() {
        return purge("system", null, false);
    }

    private PurgeResult purge(String actor, String traceId, boolean alwaysAudit) {
        Policy policy = current();
        if (policy.retentionDays() == null) {
            return new PurgeResult(false, null, null, 0);
        }
        Instant now = clock.instant();
        Instant cutoff = now.minus(Duration.ofDays(policy.retentionDays()));
        int deleted = auditRepository.deleteOlderThan(cutoff);
        if (alwaysAudit || deleted > 0) {
            auditRepository.append(new AuditEvent(
                    idGenerator.generate(),
                    "audit.retention.purge",
                    actor == null || actor.isBlank() ? "system" : actor,
                    "audit",
                    "retention",
                    Json.toJson(Map.of(
                            "deleted", deleted,
                            "cutoff", cutoff.toString(),
                            "retentionDays", policy.retentionDays())),
                    traceId,
                    now));
        }
        return new PurgeResult(true, policy.retentionDays(), cutoff, deleted);
    }
}

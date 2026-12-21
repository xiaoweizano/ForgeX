package dev.forgex.app.config;

import dev.forgex.core.audit.AuditRetentionService;
import dev.forgex.core.generation.ArtifactRetentionCleaner;
import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.storage.FileSystemGeneratedArtifactStore;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Scheduled retention maintenance: artifacts whose retention window has ended are deleted (blob
 * then row) in bounded batches (pinned artifacts are never removed), and audit events older than
 * the configured organization retention window are purged (V2.1). Failures never take the
 * application down.
 */
@Configuration
@EnableScheduling
public class RetentionConfiguration {

    private static final Logger log = LoggerFactory.getLogger(RetentionConfiguration.class);

    @Bean
    public ArtifactRetentionCleaner artifactRetentionCleaner(
            GeneratedArtifactRepository artifactRepository, FileSystemGeneratedArtifactStore artifactStore) {
        return new ArtifactRetentionCleaner(artifactRepository, artifactStore);
    }

    @Bean
    public RetentionSweeper retentionSweeper(
            ArtifactRetentionCleaner cleaner, AuditRetentionService auditRetentionService, Clock clock) {
        return new RetentionSweeper(cleaner, auditRetentionService, clock);
    }

    /** runs the retention cleanup on a schedule; failures never take the application down. */
    public static class RetentionSweeper {

        private final ArtifactRetentionCleaner cleaner;
        private final AuditRetentionService auditRetentionService;
        private final Clock clock;

        RetentionSweeper(ArtifactRetentionCleaner cleaner, AuditRetentionService auditRetentionService, Clock clock) {
            this.cleaner = cleaner;
            this.auditRetentionService = auditRetentionService;
            this.clock = clock;
        }

        /** Runs hourly with a short initial delay so startup is never blocked by cleanup. */
        @Scheduled(initialDelay = 60_000, fixedDelay = 3_600_000)
        public void cleanExpiredArtifacts() {
            try {
                Instant now = clock.instant();
                int removed = cleaner.cleanExpired(now);
                if (removed > 0) {
                    log.info("Retention cleanup removed {} expired artifact(s) as of {}.", removed, now);
                }
            } catch (RuntimeException e) {
                // Cleanup must never take the application down; the next run retries.
                log.warn("Retention cleanup failed; it will be retried on the next run.", e);
            }
        }

        /** Purges audit events beyond the configured retention window; silent when nothing is due. */
        @Scheduled(initialDelay = 120_000, fixedDelay = 3_600_000)
        public void purgeExpiredAuditEvents() {
            try {
                var result = auditRetentionService.purgeScheduled();
                if (result.deleted() > 0) {
                    log.info(
                            "Audit retention purged {} event(s) older than {} ({} day window).",
                            result.deleted(),
                            result.cutoff(),
                            result.retentionDays());
                }
            } catch (RuntimeException e) {
                log.warn("Audit retention purge failed; it will be retried on the next run.", e);
            }
        }
    }
}

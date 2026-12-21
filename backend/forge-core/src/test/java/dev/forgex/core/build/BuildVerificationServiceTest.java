package dev.forgex.core.build;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.build.ports.BuildLogStore;
import dev.forgex.core.build.ports.BuildVerificationRepository;
import dev.forgex.core.generation.GeneratedArtifactRecord;
import dev.forgex.core.generation.GenerationJobRecord;
import dev.forgex.core.generation.GenerationJobStatus;
import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.core.generation.ports.GenerationJobRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BuildVerificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private InMemoryJobs jobs;
    private InMemoryArtifacts artifacts;
    private InMemoryVerifications verifications;
    private InMemoryLogs logs;
    private InMemoryAudit audit;

    @BeforeEach
    void setUp() {
        jobs = new InMemoryJobs();
        artifacts = new InMemoryArtifacts();
        verifications = new InMemoryVerifications();
        logs = new InMemoryLogs();
        audit = new InMemoryAudit();
    }

    @Test
    void runsVerifierAndStoresSanitizedLog() {
        jobs.add("JOB", GenerationJobStatus.COMPLETED);
        artifacts.add("JOB");
        BuildVerificationService service = service(
                policy(true, false),
                (zip, policy) -> new BuildVerificationOutcome(
                        BuildVerificationStatus.PASSED,
                        0,
                        1234L,
                        "[INFO] BUILD SUCCESS\npassword=supersecret\n",
                        policy.command()));

        BuildVerificationRecord record = service.verify("JOB", "zip".getBytes(), "tester", "trace-1");

        assertThat(record.status()).isEqualTo(BuildVerificationStatus.PASSED);
        assertThat(record.exitCode()).isZero();
        assertThat(logs.stored).doesNotContain("supersecret");
        assertThat(logs.stored).contains("BUILD SUCCESS");
        assertThat(verifications.inserts).isEqualTo(1);
        assertThat(verifications.records).hasSize(1);
        assertThat(verifications.records.get(0).commandProfile()).isEqualTo("mvn -B verify");
        assertThat(audit.events).anyMatch(event -> event.eventType().equals("generation.verify.passed"));
    }

    @Test
    void rejectsServerModeWithoutSandboxWorker() {
        jobs.add("JOB", GenerationJobStatus.COMPLETED);
        artifacts.add("JOB");
        BuildVerificationService service = service(policy(true, true), (zip, policy) -> {
            throw new AssertionError("verifier must not run in server mode");
        });

        assertThatThrownBy(() -> service.verify("JOB", "zip".getBytes(), "tester", "trace-1"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("not available");
        assertThat(verifications.records)
                .singleElement()
                .satisfies(record -> assertThat(record.status()).isEqualTo(BuildVerificationStatus.REJECTED));
    }

    @Test
    void refusesJobsThatAreNotCompleted() {
        jobs.add("JOB", GenerationJobStatus.BLOCKED);
        BuildVerificationService service = service(policy(true, false), (zip, policy) -> {
            throw new AssertionError("must not run");
        });

        assertThatThrownBy(() -> service.verify("JOB", new byte[0], "tester", "trace-1"))
                .hasMessageContaining("completed generation");
    }

    @Test
    void unknownJobIsNotFound() {
        BuildVerificationService service = service(policy(true, false), (zip, policy) -> {
            throw new AssertionError("must not run");
        });
        assertThatThrownBy(() -> service.verify("MISSING", new byte[0], "tester", "trace-1"))
                .hasMessageContaining("not found");
    }

    @Test
    void verifierCrashIsRecordedAsFailure() {
        jobs.add("JOB", GenerationJobStatus.COMPLETED);
        artifacts.add("JOB");
        BuildVerificationService service = service(policy(true, false), (zip, policy) -> {
            throw new IllegalStateException("boom");
        });

        BuildVerificationRecord record = service.verify("JOB", "zip".getBytes(), "tester", "trace-1");

        assertThat(record.status()).isEqualTo(BuildVerificationStatus.FAILED);
        assertThat(record.exitCode()).isEqualTo(-1);
        assertThat(logs.stored).contains("failed to start");
    }

    private BuildVerificationService service(
            BuildVerificationPolicy policy, dev.forgex.core.build.ports.BuildVerifier verifier) {
        return new BuildVerificationService(
                jobs, artifacts, verifications, verifier, logs, audit, () -> "VERIFICATION-ULID", CLOCK, policy);
    }

    private static BuildVerificationPolicy policy(boolean enabled, boolean serverMode) {
        return new BuildVerificationPolicy(
                enabled,
                serverMode,
                serverMode ? "sandbox-worker" : "subprocess",
                List.of("mvn", "-B", "verify"),
                600,
                1024,
                false,
                null);
    }

    private static GenerationJobRecord job(String id, GenerationJobStatus status) {
        return new GenerationJobRecord(
                id,
                status.name(),
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "demo",
                "{}",
                "0".repeat(64),
                status == GenerationJobStatus.COMPLETED ? "SNAP" : null,
                null,
                null,
                null,
                null,
                null,
                null,
                NOW,
                NOW);
    }

    private static GeneratedArtifactRecord artifact(String jobId) {
        return new GeneratedArtifactRecord(
                "ARTIFACT",
                jobId,
                "demo.zip",
                "artifacts/demo.zip",
                "a".repeat(64),
                100,
                NOW.plusSeconds(86_400),
                false,
                NOW);
    }

    private static final class InMemoryJobs implements GenerationJobRepository {
        private final Map<String, GenerationJobRecord> records = new LinkedHashMap<>();

        void add(String id, GenerationJobStatus status) {
            records.put(id, job(id, status));
        }

        @Override
        public void insert(GenerationJobRecord record) {
            records.put(record.id(), record);
        }

        @Override
        public Optional<GenerationJobRecord> findById(String id) {
            return Optional.ofNullable(records.get(id));
        }

        @Override
        public Optional<GenerationJobRecord> findByClientRequestId(String clientRequestId) {
            return Optional.empty();
        }

        @Override
        public dev.forgex.core.shared.Page<GenerationJobRecord> list(
                dev.forgex.core.shared.PageRequest request, GenerationJobStatus status, String q, String actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void markStatus(String id, GenerationJobStatus status, Instant at) {}

        @Override
        public void linkTemplateVersion(String id, String version, Instant at) {}

        @Override
        public void markPlanned(String id, String planSnapshotId, Instant at) {}

        @Override
        public void markCompleted(String id, String reportStorageKey, Instant at) {}

        @Override
        public void markBlocked(String id, String errorCode, String errorMessage, String diagnosticsJson, Instant at) {}

        @Override
        public void markFailed(String id, String errorCode, String errorMessage, Instant at) {}
    }

    private static final class InMemoryArtifacts implements GeneratedArtifactRepository {
        private final Map<String, GeneratedArtifactRecord> records = new LinkedHashMap<>();

        void add(String jobId) {
            records.put(jobId, artifact(jobId));
        }

        @Override
        public void insert(GeneratedArtifactRecord record) {
            records.put(record.jobId(), record);
        }

        @Override
        public Optional<GeneratedArtifactRecord> findPrimaryByJob(String jobId) {
            return Optional.ofNullable(records.get(jobId));
        }

        @Override
        public java.util.List<GeneratedArtifactRecord> findExpiredBefore(java.time.Instant cutoff, int limit) {
            return java.util.List.of();
        }

        @Override
        public boolean deleteById(String id) {
            return records.remove(id) != null;
        }
    }

    private static final class InMemoryVerifications implements BuildVerificationRepository {
        private final List<BuildVerificationRecord> records = new ArrayList<>();
        private int inserts;

        @Override
        public void insert(BuildVerificationRecord record) {
            inserts++;
            records.add(record);
        }

        @Override
        public void update(BuildVerificationRecord record) {
            for (int i = 0; i < records.size(); i++) {
                if (records.get(i).id().equals(record.id())) {
                    records.set(i, record);
                    return;
                }
            }
        }

        @Override
        public Optional<BuildVerificationRecord> findLatestByJob(String jobId) {
            return records.stream()
                    .filter(record -> record.jobId().equals(jobId))
                    .reduce((first, second) -> second);
        }
    }

    private static final class InMemoryLogs implements BuildLogStore {
        private String stored = "";

        @Override
        public String store(String jobId, String log) {
            stored = log;
            return "logs/build.log";
        }

        @Override
        public String read(String storageKey) {
            return stored;
        }
    }

    private static final class InMemoryAudit implements AuditEventRepository {
        private final List<AuditEvent> events = new ArrayList<>();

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
        public int deleteOlderThan(java.time.Instant cutoff) {
            throw new UnsupportedOperationException();
        }
    }
}

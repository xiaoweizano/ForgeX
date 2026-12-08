package dev.forgex.core.build;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.build.ports.BuildLogStore;
import dev.forgex.core.build.ports.BuildVerificationRepository;
import dev.forgex.core.build.ports.BuildVerifier;
import dev.forgex.core.generation.GeneratedArtifactRecord;
import dev.forgex.core.generation.GenerationJobRecord;
import dev.forgex.core.generation.GenerationJobStatus;
import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.core.generation.ports.GenerationJobRepository;
import dev.forgex.core.packages.Json;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * Build verification use case (ADR-016): explicit user action only, completed artifacts only,
 * never mutates the generation artifact, discovery of the latest attempt, and rejection in server
 * mode until a sandbox worker exists.
 */
public class BuildVerificationService {

    private final GenerationJobRepository jobRepository;
    private final GeneratedArtifactRepository artifactRepository;
    private final BuildVerificationRepository verificationRepository;
    private final BuildVerifier buildVerifier;
    private final BuildLogStore logStore;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;
    private final BuildVerificationPolicy policy;

    public BuildVerificationService(
            GenerationJobRepository jobRepository,
            GeneratedArtifactRepository artifactRepository,
            BuildVerificationRepository verificationRepository,
            BuildVerifier buildVerifier,
            BuildLogStore logStore,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock,
            BuildVerificationPolicy policy) {
        this.jobRepository = jobRepository;
        this.artifactRepository = artifactRepository;
        this.verificationRepository = verificationRepository;
        this.buildVerifier = buildVerifier;
        this.logStore = logStore;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.policy = policy;
    }

    public BuildVerificationRecord verify(String jobId, byte[] artifactZip, String actor, String traceId) {
        GenerationJobRecord job = jobRepository
                .findById(jobId)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job not found."));
        if (!GenerationJobStatus.COMPLETED.name().equals(job.status())) {
            throw new ForgeXException(ApiErrorCode.CONFLICT, "Build verification requires a completed generation.");
        }
        GeneratedArtifactRecord artifact = artifactRepository
                .findPrimaryByJob(jobId)
                .orElseThrow(
                        () -> new ForgeXException(ApiErrorCode.CONFLICT, "The generated artifact is not available."));

        Instant now = clock.instant();
        String verificationId = idGenerator.generate();
        if (!policy.permitted()) {
            BuildVerificationRecord rejected = new BuildVerificationRecord(
                    verificationId,
                    jobId,
                    BuildVerificationStatus.REJECTED,
                    String.join(" ", policy.command()),
                    null,
                    0L,
                    null,
                    null,
                    now,
                    now);
            verificationRepository.insert(rejected);
            audit(jobId, "generation.verify.rejected", actor, traceId, now);
            throw new ForgeXException(
                    ApiErrorCode.BUILD_VERIFICATION_UNAVAILABLE,
                    "Build verification is not available in this deployment mode.");
        }

        BuildVerificationRecord running = new BuildVerificationRecord(
                verificationId,
                jobId,
                BuildVerificationStatus.RUNNING,
                String.join(" ", policy.command()),
                null,
                null,
                null,
                now,
                null,
                now);
        verificationRepository.insert(running);

        BuildVerificationOutcome outcome;
        try {
            outcome = buildVerifier.verify(artifactZip, policy);
        } catch (RuntimeException e) {
            outcome = new BuildVerificationOutcome(
                    BuildVerificationStatus.FAILED,
                    -1,
                    Math.max(0, java.time.Duration.between(now, clock.instant()).toMillis()),
                    "Build verification failed to start: " + e.getClass().getSimpleName(),
                    policy.command());
        }
        String logKey = logStore.store(jobId, BuildLogSanitizer.sanitize(outcome.log()));
        BuildVerificationRecord finished = new BuildVerificationRecord(
                verificationId,
                jobId,
                outcome.status(),
                outcome.commandProfile(),
                outcome.exitCode(),
                outcome.durationMs(),
                logKey,
                now,
                clock.instant(),
                now);
        verificationRepository.update(finished);
        audit(
                jobId,
                "generation.verify." + outcome.status().name().toLowerCase(java.util.Locale.ROOT),
                actor,
                traceId,
                clock.instant());
        return finished;
    }

    public Optional<BuildVerificationRecord> latest(String jobId) {
        return verificationRepository.findLatestByJob(jobId);
    }

    public String log(String storageKey) {
        return logStore.read(storageKey);
    }

    public BuildVerificationPolicy policy() {
        return policy;
    }

    private void audit(String jobId, String eventType, String actor, String traceId, Instant at) {
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor,
                "generation_job",
                jobId,
                Json.toJson(Map.of("jobId", jobId)),
                traceId,
                at));
    }
}

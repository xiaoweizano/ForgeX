package dev.forgex.core.generation;

import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;

/**
 * Local-mode platform use case for V1.3 directory writes: adds job lookup, artifact expiry checks
 * and auditing on top of the transport-free {@link ArchiveWriter}, which also backs the local
 * agent, so both surfaces enforce the identical safety rules.
 */
public class DirectoryWriteService {

    private final GenerationJobService jobService;
    private final ArchiveWriter writer;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public DirectoryWriteService(
            GenerationJobService jobService,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.jobService = Objects.requireNonNull(jobService, "jobService");
        this.auditRepository = Objects.requireNonNull(auditRepository, "auditRepository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.writer = new ArchiveWriter(clock);
    }

    /** Preflight: compares the job's artifact with the target directory, writing nothing. */
    public ArchiveWriter.WritePreview preview(String jobId, String directory) {
        return writer.preview(jobService.download(jobId), directory);
    }

    /** Executes the write with explicit per-file decisions; overwrites are backed up first. */
    public ArchiveWriter.WriteOutcome write(
            String jobId, String directory, Map<String, String> decisions, String actor, String traceId) {
        ArchiveWriter.WriteOutcome outcome = writer.write(jobService.download(jobId), directory, decisions, jobId);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "generation.write-local-directory",
                actor,
                "generation_job",
                jobId,
                Json.toJson(Map.of(
                        "directory", outcome.directory(),
                        "written", outcome.written().size(),
                        "unchanged", outcome.unchanged().size(),
                        "skipped", outcome.skipped().size(),
                        "backedUp", outcome.backedUp().size())),
                traceId,
                clock.instant()));
        return outcome;
    }
}

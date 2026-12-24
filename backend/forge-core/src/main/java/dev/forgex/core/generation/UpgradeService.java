package dev.forgex.core.generation;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.common.id.Ulids;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.generation.ports.PlanSnapshotRepository;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.GenerationException;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.Json;
import dev.forgex.core.resolver.PlanDiagnostic;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Upgrade assistant (V3.2, ADR-046): moves a project directory that was written from an earlier
 * generation job onto the job's freshly re-resolved plan. Preview never touches the directory and
 * classifies every file the new plan would add or change ({@link UpgradeDiff}). Execution requires
 * an explicit decision for every locally modified file (replace / keep / merge-later), creates the
 * new generation as an ordinary immutable job (the previous artifact stays as backup), writes only
 * the diff's files, backs up every overwrite under {@code .forgex-backup/} and never deletes files
 * the new plan dropped.
 */
public class UpgradeService {

    private final GenerationJobService jobService;
    private final PlanSnapshotRepository snapshotRepository;
    private final Resolver resolver;
    private final Generator generator;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;
    private final boolean allowUncatalogedVersions;
    private final ArchiveWriter writer;

    public UpgradeService(
            GenerationJobService jobService,
            PlanSnapshotRepository snapshotRepository,
            Resolver resolver,
            Generator generator,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock,
            boolean allowUncatalogedVersions) {
        this.jobService = Objects.requireNonNull(jobService, "jobService");
        this.snapshotRepository = Objects.requireNonNull(snapshotRepository, "snapshotRepository");
        this.resolver = Objects.requireNonNull(resolver, "resolver");
        this.generator = Objects.requireNonNull(generator, "generator");
        this.auditRepository = Objects.requireNonNull(auditRepository, "auditRepository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.allowUncatalogedVersions = allowUncatalogedVersions;
        this.writer = new ArchiveWriter(clock);
    }

    public UpgradeResult upgrade(
            String jobId,
            String directory,
            boolean confirmed,
            Map<String, String> rawDecisions,
            List<String> acknowledgedWarnings,
            String clientRequestId,
            String actor,
            String traceId) {
        if (!Ulids.isValid(jobId)) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Generation id must be a 26-character ULID.");
        }
        GenerationJobRecord previous = jobService
                .findById(jobId)
                .map(GenerationJobResult::job)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job not found."));
        Path root = ArchiveWriter.validatedDirectory(directory);
        JsonNode oldReport = jobService.report(jobId);
        Map<String, String> decisions = rawDecisions == null ? Map.of() : rawDecisions;
        for (Map.Entry<String, String> decision : decisions.entrySet()) {
            if (!UpgradeDiff.DECISIONS.contains(decision.getValue())) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Decision for '" + decision.getKey() + "' must be 'replace', 'keep' or 'merge-later'.");
            }
        }

        JsonNode specNode = Json.parseJson(previous.specJson());
        ResolutionOutcome outcome = resolver.resolve(ProjectSpec.parse(specNode), allowUncatalogedVersions);
        List<TemplateMigration> migrations = migrationsFor(jobId, previous, outcome);
        if (outcome.isBlocked()) {
            return blocked(
                    previous,
                    root,
                    outcome.status(),
                    specNode,
                    confirmed,
                    acknowledgedWarnings,
                    clientRequestId,
                    actor,
                    traceId,
                    migrations,
                    outcome.diagnostics());
        }

        GeneratedProject generated;
        try {
            generated = generator.generate(outcome.plan());
        } catch (GenerationException e) {
            String status = e.kind() == GenerationException.Kind.BLOCKED ? "blocked" : "failed";
            return blocked(
                    previous,
                    root,
                    status,
                    specNode,
                    confirmed,
                    acknowledgedWarnings,
                    clientRequestId,
                    actor,
                    traceId,
                    migrations,
                    e.diagnostics());
        }

        UpgradeDiff diff = UpgradeDiff.compute(oldReport, generated.files(), localSource(root));
        validateDecisionTargets(diff, decisions);
        PlanDiff planDiff = snapshotRepository
                .findByJobId(jobId)
                .map(snapshot -> PlanDiff.diff(Json.parseJson(snapshot.planJson()), outcome.plan()))
                .orElse(null);

        if (!confirmed) {
            audit(jobId, "generation.upgrade.preview", actor, traceId, previewDetail(diff, decisions));
            return new UpgradeResult(
                    "preview",
                    outcome.status(),
                    jobId,
                    root.toString(),
                    diff,
                    null,
                    null,
                    planDiff,
                    migrations,
                    outcome.diagnostics());
        }

        // Missing decisions for locally modified files fail before a new job is created.
        requireDecisions(diff, decisions);

        // Same deterministic input as the preview resolve; create re-runs it and owns persistence.
        GenerationJobResult newJob = jobService.create(specNode, acknowledgedWarnings, clientRequestId, actor, traceId);
        if (!GenerationJobStatus.COMPLETED.name().equals(newJob.job().status())) {
            audit(
                    jobId,
                    "generation.upgrade.executed",
                    actor,
                    traceId,
                    executedDetail(newJob.job().id(), diff, decisions, null));
            return new UpgradeResult(
                    "executed",
                    newJob.job().status(),
                    jobId,
                    root.toString(),
                    UpgradeDiff.empty(),
                    newJob,
                    null,
                    planDiff,
                    migrations,
                    newJob.diagnostics());
        }

        // Re-classify against the directory right before writing: a file edited after the preview
        // still needs an explicit decision, and no local work is overwritten silently.
        UpgradeDiff fresh = UpgradeDiff.compute(oldReport, generated.files(), localSource(root));
        validateDecisionTargets(fresh, decisions);
        requireDecisions(fresh, decisions);

        Map<String, byte[]> writeSet = new TreeMap<>();
        Map<String, String> archiveDecisions = new LinkedHashMap<>();
        for (UpgradeDiff.Entry entry : fresh.entries()) {
            if (UpgradeDiff.STATE_REMOVED_FROM_PLAN.equals(entry.state())) {
                continue; // dropped from the new plan; never deleted
            }
            writeSet.put(entry.path(), generated.files().get(entry.path()));
            if (UpgradeDiff.STATE_UNCHANGED_SINCE_GENERATION.equals(entry.state())) {
                archiveDecisions.put(entry.path(), ArchiveWriter.DECISION_OVERWRITE);
            } else if (entry.requiresDecision()) {
                archiveDecisions.put(
                        entry.path(),
                        UpgradeDiff.DECISION_REPLACE.equals(decisions.get(entry.path()))
                                ? ArchiveWriter.DECISION_OVERWRITE
                                : ArchiveWriter.DECISION_SKIP);
            }
        }
        ArchiveWriter.WriteOutcome writeOutcome = writer.write(
                DeterministicZip.build(writeSet),
                root.toString(),
                archiveDecisions,
                newJob.job().id());

        UpgradeDiff applied = fresh.withDecisions(decisions);
        audit(
                jobId,
                "generation.upgrade.executed",
                actor,
                traceId,
                executedDetail(newJob.job().id(), applied, decisions, writeOutcome));
        return new UpgradeResult(
                "executed",
                newJob.job().status(),
                jobId,
                root.toString(),
                applied,
                newJob,
                writeOutcome,
                planDiff,
                migrations,
                outcome.diagnostics());
    }

    // ------------------------------------------------------------------ helpers

    private UpgradeResult blocked(
            GenerationJobRecord previous,
            Path root,
            String status,
            JsonNode specNode,
            boolean confirmed,
            List<String> acknowledgedWarnings,
            String clientRequestId,
            String actor,
            String traceId,
            List<TemplateMigration> migrations,
            List<PlanDiagnostic> diagnostics) {
        if (!confirmed) {
            audit(previous.id(), "generation.upgrade.preview", actor, traceId, Map.of("status", status));
            return new UpgradeResult(
                    "preview",
                    status,
                    previous.id(),
                    root.toString(),
                    UpgradeDiff.empty(),
                    null,
                    null,
                    null,
                    migrations,
                    diagnostics);
        }
        GenerationJobResult newJob = jobService.create(specNode, acknowledgedWarnings, clientRequestId, actor, traceId);
        audit(
                previous.id(),
                "generation.upgrade.executed",
                actor,
                traceId,
                Map.of("status", newJob.job().status(), "newJobId", newJob.job().id()));
        return new UpgradeResult(
                "executed",
                newJob.job().status(),
                previous.id(),
                root.toString(),
                UpgradeDiff.empty(),
                newJob,
                null,
                null,
                migrations,
                diagnostics);
    }

    /** Applicable template migration recipes (V3.3, ADR-047): advisory hints only, never executed. */
    private List<TemplateMigration> migrationsFor(
            String jobId, GenerationJobRecord previous, ResolutionOutcome outcome) {
        if (outcome.template() == null) {
            return List.of();
        }
        String fromVersion = previous.templateVersion();
        if (fromVersion == null) {
            fromVersion = snapshotRepository
                    .findByJobId(jobId)
                    .map(snapshot -> Json.parseJson(snapshot.planJson())
                            .path("template")
                            .path("version")
                            .asText(null))
                    .orElse(null);
        }
        JsonNode manifest = Json.parseJson(outcome.template().manifestJson());
        return TemplateMigration.applicable(
                manifest, fromVersion, outcome.template().version());
    }

    /**
     * Decisions may only target files that actually require one, so typos and stale decisions are
     * rejected in both preview and execution; a preview may omit decisions to see what is needed.
     */
    private static void validateDecisionTargets(UpgradeDiff diff, Map<String, String> decisions) {
        Map<String, UpgradeDiff.Entry> byPath = new LinkedHashMap<>();
        for (UpgradeDiff.Entry entry : diff.entries()) {
            byPath.put(entry.path(), entry);
        }
        for (String path : decisions.keySet()) {
            UpgradeDiff.Entry entry = byPath.get(path);
            if (entry == null) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Decision for unknown file '" + path + "'.");
            }
            if (!entry.requiresDecision()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "File '" + path + "' was not modified locally; no decision applies to it.");
            }
        }
    }

    /** Execution cannot start until every locally modified file has an explicit decision. */
    private static void requireDecisions(UpgradeDiff diff, Map<String, String> decisions) {
        for (UpgradeDiff.Entry entry : diff.entries()) {
            if (entry.requiresDecision() && !decisions.containsKey(entry.path())) {
                throw new ForgeXException(
                        ApiErrorCode.CONFLICT,
                        "File '" + entry.path() + "' was modified locally; choose replace, keep or merge-later.");
            }
        }
    }

    private static UpgradeDiff.LocalFileSource localSource(Path root) {
        return relative -> {
            Path file = ArchiveWriter.resolveEntry(root, relative);
            if (!Files.exists(file)) {
                return null;
            }
            if (!Files.isRegularFile(file)) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED, "Target path is not a regular file: " + relative);
            }
            try {
                return Files.readAllBytes(file);
            } catch (IOException e) {
                throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "A target file could not be read: " + relative, e);
            }
        };
    }

    private static Map<String, Object> previewDetail(UpgradeDiff diff, Map<String, String> decisions) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("state", "preview");
        detail.put("summary", summaryDetail(diff));
        detail.put("decisions", decisions.size());
        return detail;
    }

    private static Map<String, Object> executedDetail(
            String newJobId, UpgradeDiff diff, Map<String, String> decisions, ArchiveWriter.WriteOutcome outcome) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("state", "executed");
        detail.put("newJobId", newJobId);
        detail.put("summary", summaryDetail(diff));
        detail.put("decisions", decisions.size());
        if (outcome != null) {
            detail.put("written", outcome.written().size());
            detail.put("skipped", outcome.skipped().size());
            detail.put("backedUp", outcome.backedUp().size());
        }
        return detail;
    }

    private static Map<String, Object> summaryDetail(UpgradeDiff diff) {
        UpgradeDiff.Summary summary = diff.summary();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("newFiles", summary.newFiles());
        detail.put("unchangedSinceGeneration", summary.unchangedSinceGeneration());
        detail.put("userModified", summary.userModified());
        detail.put("upToDate", summary.upToDate());
        detail.put("removedFromPlan", summary.removedFromPlan());
        return detail;
    }

    private void audit(String jobId, String eventType, String actor, String traceId, Map<String, Object> detail) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jobId", jobId);
        payload.putAll(detail);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor,
                "generation_job",
                jobId,
                Json.toJson(payload),
                traceId,
                clock.instant()));
    }

    /**
     * One upgrade step. {@code write} is present only when an execution actually wrote files;
     * {@code job} is present only in the executed mode.
     */
    public record UpgradeResult(
            String mode,
            String status,
            String oldJobId,
            String directory,
            UpgradeDiff diff,
            GenerationJobResult job,
            ArchiveWriter.WriteOutcome write,
            PlanDiff planDiff,
            List<TemplateMigration> migrations,
            List<PlanDiagnostic> diagnostics) {

        public UpgradeResult {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(oldJobId, "oldJobId");
            Objects.requireNonNull(directory, "directory");
            Objects.requireNonNull(diff, "diff");
            migrations = List.copyOf(migrations);
            diagnostics = List.copyOf(diagnostics);
        }
    }
}

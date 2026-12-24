package dev.forgex.core.generation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.core.generation.ports.GeneratedArtifactStore;
import dev.forgex.core.generation.ports.GenerationJobRepository;
import dev.forgex.core.generation.ports.PlanSnapshotRepository;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.GenerationException;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.Json;
import dev.forgex.core.resolver.PlanDiagnostic;
import dev.forgex.core.resolver.PlanDiagnosticJson;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Web workflow use case: create a generation job (resolve → persist plan → render → package),
 * persisting job, immutable plan snapshot and artifact. Completion is synchronous while keeping
 * the frozen contract's 202 Accepted response shape valid.
 */
public class GenerationJobService {

    private final GenerationJobRepository jobRepository;
    private final PlanSnapshotRepository snapshotRepository;
    private final GeneratedArtifactRepository artifactRepository;
    private final GeneratedArtifactStore artifactStore;
    private final Resolver resolver;
    private final Generator generator;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;
    private final int artifactRetentionDays;
    private final boolean allowUncatalogedVersions;
    private final String generatorVersion;

    public GenerationJobService(
            GenerationJobRepository jobRepository,
            PlanSnapshotRepository snapshotRepository,
            GeneratedArtifactRepository artifactRepository,
            GeneratedArtifactStore artifactStore,
            Resolver resolver,
            Generator generator,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock,
            int artifactRetentionDays,
            boolean allowUncatalogedVersions,
            String generatorVersion) {
        this.jobRepository = jobRepository;
        this.snapshotRepository = snapshotRepository;
        this.artifactRepository = artifactRepository;
        this.artifactStore = artifactStore;
        this.resolver = resolver;
        this.generator = generator;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.artifactRetentionDays = artifactRetentionDays;
        this.allowUncatalogedVersions = allowUncatalogedVersions;
        this.generatorVersion = generatorVersion;
    }

    /** Create-or-return (idempotent by clientRequestId). */
    public GenerationJobResult create(
            JsonNode specNode,
            List<String> acknowledgedWarnings,
            String clientRequestId,
            String actor,
            String traceId) {
        Optional<GenerationJobRecord> existing =
                clientRequestId == null ? Optional.empty() : jobRepository.findByClientRequestId(clientRequestId);
        if (existing.isPresent()) {
            return resultFor(existing.get(), List.of(), true);
        }

        String specJson = CanonicalJson.serialize(specNode);
        String specSha256 = Sha256.hex(specJson);
        Instant now = clock.instant();
        String jobId = idGenerator.generate();
        ProjectSpec spec = ProjectSpec.parse(specNode);
        GenerationJobRecord job = new GenerationJobRecord(
                jobId,
                GenerationJobStatus.CREATED.name(),
                spec.templateId(),
                null,
                spec.groupId(),
                spec.artifactId(),
                specJson,
                specSha256,
                null,
                clientRequestId,
                null,
                null,
                null,
                null,
                actor,
                now,
                now);
        jobRepository.insert(job);

        ResolutionOutcome outcome = resolver.resolve(spec, allowUncatalogedVersions);
        if (outcome.isBlocked()) {
            jobRepository.markBlocked(
                    jobId,
                    PlanDiagnosticJson.firstCode(outcome.diagnostics()),
                    PlanDiagnosticJson.firstMessage(outcome.diagnostics()),
                    PlanDiagnosticJson.toJson(outcome.diagnostics()),
                    clock.instant());
            audit(jobId, "generation.blocked", actor, traceId, clock.instant());
            return resultFor(reload(jobId), outcome.diagnostics(), false);
        }

        var plan = outcome.plan();
        String planJson = CanonicalJson.serialize(plan);
        String planSha256 = plan.path("planHash").asText();
        var snapshot = new PlanSnapshotRecord(
                idGenerator.generate(),
                jobId,
                planJson,
                planSha256,
                generatorVersion,
                plan.path("catalogVersion").asText(),
                clock.instant());
        snapshotRepository.insert(snapshot);
        jobRepository.linkTemplateVersion(
                jobId, outcome.template() == null ? null : outcome.template().version(), clock.instant());
        jobRepository.markPlanned(jobId, snapshot.id(), clock.instant());

        GeneratedProject generated;
        try {
            generated = generator.generate(plan);
        } catch (GenerationException e) {
            if (e.kind() == GenerationException.Kind.BLOCKED) {
                jobRepository.markBlocked(
                        jobId,
                        PlanDiagnosticJson.firstCode(e.diagnostics()),
                        PlanDiagnosticJson.firstMessage(e.diagnostics()),
                        PlanDiagnosticJson.toJson(e.diagnostics()),
                        clock.instant());
                audit(jobId, "generation.blocked", actor, traceId, clock.instant());
                return resultFor(reload(jobId), e.diagnostics(), false);
            }
            jobRepository.markFailed(jobId, "GENERATION_FAILED", e.getMessage(), clock.instant());
            audit(jobId, "generation.failed", actor, traceId, clock.instant());
            return resultFor(reload(jobId), e.diagnostics(), false);
        }

        Instant completedAt = clock.instant();
        Instant expiresAt = completedAt.plus(Duration.ofDays(artifactRetentionDays));
        String zipKey = artifactStore.store(generated.zip(), "zip");
        var artifact = new GeneratedArtifactRecord(
                idGenerator.generate(),
                jobId,
                spec.artifactId() + "-" + spec.projectVersion() + ".zip",
                zipKey,
                generated.zipSha256(),
                generated.zip().length,
                expiresAt,
                false,
                completedAt);
        artifactRepository.insert(artifact);

        String reportKey = artifactStore.store(
                CanonicalJson.serialize(generated.report()).getBytes(java.nio.charset.StandardCharsets.UTF_8), "json");
        jobRepository.markCompleted(jobId, reportKey, completedAt);
        audit(jobId, "generation.completed", actor, traceId, completedAt);
        return resultFor(reload(jobId), diagnosticsFromPlan(plan), false);
    }

    public Optional<GenerationJobResult> findById(String jobId) {
        return jobRepository.findById(jobId).map(job -> resultFor(job, List.of(), false));
    }

    /**
     * Regeneration (V1.2): re-resolves the job's persisted spec and reports the structural
     * difference against the job's plan snapshot. The two-phase contract enforces the safety rule —
     * the preview never mutates anything, and only an explicit {@code confirmed} call creates the
     * new job. Artifacts are immutable, so the old generation stays available as the backup; the
     * diff lists every file the new plan would change, the basis for per-file decisions when a
     * later version writes into existing projects.
     */
    public RegenerateResult regenerate(
            String jobId,
            boolean confirmed,
            List<String> acknowledgedWarnings,
            String clientRequestId,
            String actor,
            String traceId) {
        GenerationJobRecord previous = require(jobId);
        Optional<PlanSnapshotRecord> oldSnapshot = snapshotRepository.findByJobId(jobId);
        JsonNode specNode = Json.parseJson(previous.specJson());
        ProjectSpec spec = ProjectSpec.parse(specNode);
        ResolutionOutcome outcome = resolver.resolve(spec, allowUncatalogedVersions);
        PlanDiff diff = oldSnapshot.isPresent() && outcome.plan() != null
                ? PlanDiff.diff(Json.parseJson(oldSnapshot.get().planJson()), outcome.plan())
                : null;
        List<TemplateMigration> migrations = templateMigrations(previous, oldSnapshot, outcome);
        if (!confirmed) {
            audit(jobId, "generation.regenerate.preview", actor, traceId, clock.instant());
            return new RegenerateResult("preview", outcome.status(), diff, migrations, null, outcome.diagnostics());
        }
        // Same deterministic input as the preview resolve; create re-runs it and owns persistence.
        GenerationJobResult jobResult = create(specNode, acknowledgedWarnings, clientRequestId, actor, traceId);
        audit(jobId, "generation.regenerate.executed", actor, traceId, clock.instant());
        return new RegenerateResult(
                "executed", jobResult.job().status(), diff, migrations, jobResult, jobResult.diagnostics());
    }

    /** Applicable template migration recipes (V3.3, ADR-047): advisory hints only, never executed. */
    private static List<TemplateMigration> templateMigrations(
            GenerationJobRecord previous, Optional<PlanSnapshotRecord> oldSnapshot, ResolutionOutcome outcome) {
        if (outcome.template() == null) {
            return List.of();
        }
        String fromVersion = previous.templateVersion();
        if (fromVersion == null) {
            fromVersion = oldSnapshot
                    .map(snapshot -> Json.parseJson(snapshot.planJson())
                            .path("template")
                            .path("version")
                            .asText(null))
                    .orElse(null);
        }
        return TemplateMigration.applicable(
                Json.parseJson(outcome.template().manifestJson()),
                fromVersion,
                outcome.template().version());
    }

    /**
     * One regeneration step. {@code diff} is null when the old job has no plan snapshot or the new
     * resolution is blocked; {@code migrations} lists applicable template migration recipes;
     * {@code job} is present only in the executed mode.
     */
    public record RegenerateResult(
            String mode,
            String status,
            PlanDiff diff,
            List<TemplateMigration> migrations,
            GenerationJobResult job,
            List<PlanDiagnostic> diagnostics) {
        public RegenerateResult {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(status, "status");
            migrations = List.copyOf(migrations);
            diagnostics = List.copyOf(diagnostics);
        }
    }

    /** History list with optional status, requesting-account and free-text filters (V1.2, V2.0). */
    public dev.forgex.core.shared.Page<GenerationJobRecord> list(
            dev.forgex.core.shared.PageRequest request, GenerationJobStatus status, String q, String actor) {
        return jobRepository.list(request, status, q, actor);
    }

    /** Preview derived from the immutable plan snapshot plus the generated artifact contents. */
    public JsonNode preview(String jobId) {
        GenerationJobRecord job = require(jobId);
        requirePlanned(job);
        var snapshot = snapshotRepository
                .findByJobId(jobId)
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.NOT_FOUND, "Plan snapshot for this job no longer exists."));
        JsonNode plan = Json.parseJson(snapshot.planJson());
        GeneratedArtifactRecord artifact = artifactRepository
                .findPrimaryByJob(jobId)
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.CONFLICT, "The generated artifact is not available yet."));
        byte[] zip = artifactStore.read(artifact.storageKey());

        ObjectNode preview = Json.mapper().createObjectNode();
        preview.put("planHash", snapshot.planSha256());
        int[] contentBudget = {20};
        ArrayNode tree = preview.putArray("tree");
        List<String> paths = new ArrayList<>();
        try (var zipStream = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zipStream.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                byte[] fileContent = zipStream.readAllBytes();
                paths.add(entry.getName());
                ObjectNode node = tree.addObject();
                node.put("path", entry.getName());
                node.put("sizeBytes", fileContent.length);
                if (contentBudget[0] > 0) {
                    contentBudget[0]--;
                    String text = new String(fileContent, java.nio.charset.StandardCharsets.UTF_8);
                    boolean truncated = text.length() > 20_000;
                    node.put("content", truncated ? text.substring(0, 20_000) : text);
                    node.put("truncated", truncated);
                }
            }
        } catch (java.io.IOException e) {
            throw GenerationException.failed("ARTIFACT_UNREADABLE", "The artifact ZIP could not be read.");
        }
        paths.sort(String::compareTo);
        ArrayNode fileArray = preview.putArray("files");
        paths.forEach(path -> fileArray.addObject().put("path", path));
        copyArray(plan.path("dependencies"), preview.putArray("dependencies"));
        copyArray(plan.path("capabilities"), preview.putArray("capabilities"));
        copyArray(plan.path("diagnostics"), preview.putArray("diagnostics"));
        copyArray(plan.path("requiredConfiguration"), preview.putArray("configurationChecklist"));
        copyArray(plan.path("environmentRequirements"), preview.putArray("environmentRequirements"));
        ArrayNode command = preview.putArray("buildCommand");
        plan.path("build").path("command").forEach(item -> command.add(item.asText()));
        return preview;
    }

    public GeneratedArtifactRecord artifact(String jobId) {
        GenerationJobRecord job = require(jobId);
        requirePlanned(job);
        GeneratedArtifactRecord artifact = artifactRepository
                .findPrimaryByJob(jobId)
                .orElseThrow(
                        () -> new ForgeXException(ApiErrorCode.CONFLICT, "The generated artifact is not available."));
        if (artifact.expiredAt(clock.instant())) {
            throw new ForgeXException(ApiErrorCode.ARTIFACT_EXPIRED, "The generated artifact has expired.");
        }
        return artifact;
    }

    public byte[] download(String jobId) {
        GeneratedArtifactRecord artifact = artifact(jobId);
        return artifactStore.read(artifact.storageKey());
    }

    public JsonNode report(String jobId) {
        GenerationJobRecord job = require(jobId);
        requirePlanned(job);
        if (job.reportStorageKey() == null) {
            throw new ForgeXException(ApiErrorCode.CONFLICT, "No generation report is available.");
        }
        return Json.parseJson(
                new String(artifactStore.read(job.reportStorageKey()), java.nio.charset.StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ helpers

    private GenerationJobResult resultFor(
            GenerationJobRecord job, List<PlanDiagnostic> diagnostics, boolean idempotent) {
        var artifact = artifactRepository.findPrimaryByJob(job.id()).orElse(null);
        String planHash = snapshotRepository
                .findByJobId(job.id())
                .map(PlanSnapshotRecord::planSha256)
                .orElse(null);
        return new GenerationJobResult(job, diagnostics, idempotent, artifact, planHash);
    }

    private GenerationJobRecord reload(String jobId) {
        return jobRepository
                .findById(jobId)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job vanished."));
    }

    private GenerationJobRecord require(String jobId) {
        if (!dev.forgex.common.id.Ulids.isValid(jobId)) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Generation id must be a 26-character ULID.");
        }
        return jobRepository
                .findById(jobId)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job not found."));
    }

    private static void requirePlanned(GenerationJobRecord job) {
        GenerationJobStatus status = GenerationJobStatus.valueOf(job.status());
        if (job.planSnapshotId() == null
                || (status != GenerationJobStatus.PLANNED && status != GenerationJobStatus.COMPLETED)) {
            throw new ForgeXException(ApiErrorCode.CONFLICT, "This operation needs a resolved generation plan.");
        }
    }

    private void audit(String jobId, String eventType, String actor, String traceId, Instant at) {
        auditRepository.append(new dev.forgex.core.audit.AuditEvent(
                idGenerator.generate(),
                eventType,
                actor,
                "generation_job",
                jobId,
                Json.toJson(java.util.Map.of("jobId", jobId)),
                traceId,
                at));
    }

    private List<PlanDiagnostic> diagnosticsFromPlan(JsonNode plan) {
        List<PlanDiagnostic> diagnostics = new ArrayList<>();
        plan.path("diagnostics")
                .forEach(node -> diagnostics.add(new PlanDiagnostic(
                        node.path("code").asText(),
                        switch (node.path("severity").asText()) {
                            case "warning" -> PlanDiagnostic.Severity.WARNING;
                            case "info" -> PlanDiagnostic.Severity.INFO;
                            default -> PlanDiagnostic.Severity.BLOCKED;
                        },
                        node.path("message").asText(),
                        node.hasNonNull("impact") ? node.path("impact").asText() : null,
                        node.hasNonNull("remediation")
                                ? node.path("remediation").asText()
                                : null,
                        List.of())));
        return PlanDiagnostic.sorted(diagnostics);
    }

    private static void copyArray(JsonNode source, ArrayNode target) {
        source.forEach(item -> target.add(item.deepCopy()));
    }
}

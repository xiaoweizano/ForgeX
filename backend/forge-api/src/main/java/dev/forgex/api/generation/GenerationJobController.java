package dev.forgex.api.generation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.generation.GenerationJobRecord;
import dev.forgex.core.generation.GenerationJobService;
import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.core.generation.ports.GenerationJobRepository;
import dev.forgex.core.generation.ports.PlanSnapshotRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Generation job endpoints. Jobs complete synchronously today; the 202 semantics remain valid and
 * async workers can slot in behind the same service without contract changes.
 */
@RestController
@RequestMapping("/api/v1/generations")
@Tag(name = "Generation")
public class GenerationJobController {

    private final GenerationJobService jobService;
    private final ProjectSpecValidator specValidator;
    private final GenerationJobRepository jobRepository;
    private final PlanSnapshotRepository snapshotRepository;
    private final GeneratedArtifactRepository artifactRepository;
    private final ObjectMapper objectMapper;
    private final dev.forgex.core.generation.DirectoryWriteService directoryWriteService;
    private final dev.forgex.core.generation.UpgradeService upgradeService;
    private final dev.forgex.core.generation.DriftService driftService;
    private final String runtimeMode;

    public GenerationJobController(
            GenerationJobService jobService,
            ProjectSpecValidator specValidator,
            GenerationJobRepository jobRepository,
            PlanSnapshotRepository snapshotRepository,
            GeneratedArtifactRepository artifactRepository,
            ObjectMapper objectMapper,
            dev.forgex.core.generation.DirectoryWriteService directoryWriteService,
            dev.forgex.core.generation.UpgradeService upgradeService,
            dev.forgex.core.generation.DriftService driftService,
            @org.springframework.beans.factory.annotation.Value("${forgex.runtime.mode:local}") String runtimeMode) {
        this.jobService = jobService;
        this.specValidator = specValidator;
        this.jobRepository = jobRepository;
        this.snapshotRepository = snapshotRepository;
        this.artifactRepository = artifactRepository;
        this.objectMapper = objectMapper;
        this.directoryWriteService = directoryWriteService;
        this.upgradeService = upgradeService;
        this.driftService = driftService;
        this.runtimeMode = runtimeMode;
    }

    public record CreateRequestDto(JsonNode spec, List<String> acknowledgedWarnings, String clientRequestId) {}

    /** Regenerate request: preview by default; confirmed=true executes and creates a new job. */
    public record RegenerateRequestDto(Boolean confirmed, List<String> acknowledgedWarnings, String clientRequestId) {}

    public record RegenerateDto(
            String mode,
            String status,
            JsonNode diff,
            JsonNode migrations,
            JobDto job,
            List<DiagnosticDto> diagnostics) {}

    /** Local-directory write requests (V1.3, local runtime mode). */
    public record WritePreviewRequestDto(String directory) {}

    public record WriteRequestDto(String directory, Map<String, String> decisions) {}

    /** Read-only drift analysis request (V3.2). */
    public record DriftRequestDto(String directory) {}

    /** Upgrade assistant request (V3.2): preview by default; confirmed=true executes. */
    public record UpgradeRequestDto(
            String directory,
            Boolean confirmed,
            Map<String, String> decisions,
            List<String> acknowledgedWarnings,
            String clientRequestId) {}

    public record UpgradeDto(
            String mode,
            String status,
            String oldJobId,
            String directory,
            JsonNode diff,
            JsonNode planDiff,
            JsonNode migrations,
            JobDto job,
            JsonNode write,
            List<DiagnosticDto> diagnostics) {}

    public record JobDto(
            String id,
            String status,
            TemplateRefDto template,
            ProjectDto project,
            String planHash,
            String errorCode,
            String errorMessage,
            List<DiagnosticDto> diagnostics,
            ArtifactDto artifact,
            boolean previewAvailable,
            boolean reportAvailable,
            String requestedBy,
            String createdAt,
            String updatedAt) {}

    public record TemplateRefDto(String id, String version) {}

    public record ProjectDto(String groupId, String artifactId, String name) {}

    public record ArtifactDto(String fileName, String sha256, long sizeBytes, String createdAt, String expiresAt) {}

    public record DiagnosticDto(String code, String severity, String message, String impact, String remediation) {}

    public record JobPageDto(List<JobDto> items, JobPageMeta page) {}

    public record JobPageMeta(int number, int size, long totalItems, int totalPages) {}

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Create a generation job")
    public ApiEnvelope<JobDto> create(
            @jakarta.validation.Valid @RequestBody CreateRequestDto body, HttpServletRequest request) {
        if (body.spec() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A project specification is required.");
        }
        JsonNode spec = specValidator.validate(body.spec());
        var result = jobService.create(
                spec,
                body.acknowledgedWarnings() == null ? List.of() : body.acknowledgedWarnings(),
                body.clientRequestId(),
                actor(request),
                TraceContext.from(request));
        return ApiEnvelope.ok(toDto(result), TraceContext.from(request));
    }

    @GetMapping("/{generationId}")
    @Operation(summary = "Get a generation job")
    public ApiEnvelope<JobDto> get(@PathVariable String generationId, HttpServletRequest request) {
        requireValidJobId(generationId);
        var result = jobService
                .findById(generationId)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job not found."));
        return ApiEnvelope.ok(toDto(result), TraceContext.from(request));
    }

    @GetMapping
    @Operation(summary = "List generation jobs")
    public ApiEnvelope<JobPageDto> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String actor,
            HttpServletRequest request) {
        dev.forgex.core.generation.GenerationJobStatus statusFilter = null;
        if (status != null) {
            try {
                statusFilter = dev.forgex.core.generation.GenerationJobStatus.valueOf(status);
            } catch (IllegalArgumentException e) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Unsupported status filter value.");
            }
        }
        Page<GenerationJobRecord> result = jobService.list(pageRequest(page, size), statusFilter, q, actor);
        List<JobDto> items = result.items().stream().map(this::toListDto).toList();
        return ApiEnvelope.ok(
                new JobPageDto(
                        items,
                        new JobPageMeta(result.number(), result.size(), result.totalItems(), result.totalPages())),
                TraceContext.from(request));
    }

    @GetMapping("/{generationId}/preview")
    @Operation(summary = "Preview the immutable generation plan")
    public ApiEnvelope<JsonNode> preview(@PathVariable String generationId, HttpServletRequest request) {
        requireValidJobId(generationId);
        return ApiEnvelope.ok(jobService.preview(generationId), TraceContext.from(request));
    }

    @GetMapping("/{generationId}/download")
    @Operation(summary = "Download the generated ZIP")
    public ResponseEntity<byte[]> download(@PathVariable String generationId) {
        requireValidJobId(generationId);
        var artifact = jobService.artifact(generationId);
        byte[] zip = jobService.download(generationId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + artifact.fileName() + "\"")
                .header("X-Artifact-SHA256", artifact.sha256())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(zip);
    }

    @PostMapping("/{generationId}/regenerate")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(
            summary = "Regenerate a job's project from its persisted spec",
            description = "Re-resolves the persisted spec and diffs the new plan against the job's immutable snapshot."
                    + " Default is a preview (nothing is created); confirmed=true executes and creates a new job"
                    + " while the old artifact stays available (V1.2).")
    public ApiEnvelope<RegenerateDto> regenerate(
            @PathVariable String generationId,
            @RequestBody(required = false) RegenerateRequestDto body,
            HttpServletRequest request) {
        requireValidJobId(generationId);
        boolean confirmed = body != null && Boolean.TRUE.equals(body.confirmed());
        List<String> acknowledged =
                body == null || body.acknowledgedWarnings() == null ? List.of() : body.acknowledgedWarnings();
        String clientRequestId = body == null ? null : body.clientRequestId();
        var result = jobService.regenerate(
                generationId, confirmed, acknowledged, clientRequestId, actor(request), TraceContext.from(request));
        JsonNode diff = result.diff() == null ? null : objectMapper.valueToTree(result.diff());
        JsonNode migrations = objectMapper.valueToTree(result.migrations());
        JobDto job = result.job() == null ? null : toDto(result.job());
        List<DiagnosticDto> diagnostics =
                result.diagnostics().stream().map(this::toDiagnostic).toList();
        return ApiEnvelope.ok(
                new RegenerateDto(result.mode(), result.status(), diff, migrations, job, diagnostics),
                TraceContext.from(request));
    }

    @PostMapping("/{generationId}/write/preview")
    @Operation(
            summary = "Preflight a local-directory write (local runtime mode)",
            description = "Compares the generated artifact with the target directory and reports NEW/UNCHANGED/CONFLICT"
                    + " per file without writing anything (V1.3). The target must be an existing absolute"
                    + " directory.")
    public ApiEnvelope<JsonNode> writePreview(
            @PathVariable String generationId,
            @RequestBody(required = false) WritePreviewRequestDto body,
            HttpServletRequest request) {
        requireLocalMode();
        requireValidJobId(generationId);
        var preview = directoryWriteService.preview(generationId, body == null ? null : body.directory());
        return ApiEnvelope.ok(objectMapper.valueToTree(preview), TraceContext.from(request));
    }

    @PostMapping("/{generationId}/write")
    @Operation(
            summary = "Write the generated project into a local directory (local runtime mode)",
            description =
                    "Executes the preflighted write. Every CONFLICT file needs an explicit overwrite/skip decision;"
                            + " overwrites are backed up under .forgex-backup/<jobId>-<timestamp>/ first, so every"
                            + " overwrite is reversible (V1.3).")
    public ApiEnvelope<JsonNode> writeToDirectory(
            @PathVariable String generationId,
            @RequestBody(required = false) WriteRequestDto body,
            HttpServletRequest request) {
        requireLocalMode();
        requireValidJobId(generationId);
        if (body == null || body.directory() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A target directory is required.");
        }
        var outcome = directoryWriteService.write(
                generationId, body.directory(), body.decisions(), actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(objectMapper.valueToTree(outcome), TraceContext.from(request));
    }

    @PostMapping("/{generationId}/upgrade")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(
            summary = "Upgrade a locally written project to the job's freshly resolved plan (local runtime mode)",
            description = "Preview by default: classifies every file the new plan would add or change against the"
                    + " directory and the old generation report checksums (NEW, UNCHANGED_SINCE_GENERATION,"
                    + " USER_MODIFIED, UP_TO_DATE, REMOVED_FROM_PLAN) without writing anything. confirmed=true"
                    + " requires an explicit replace/keep/merge-later decision for every locally modified file,"
                    + " creates the new generation as an immutable job (the old artifact stays as backup), backs up"
                    + " every overwritten file under .forgex-backup/ and never deletes files dropped by the plan"
                    + " (V3.2).")
    public ApiEnvelope<UpgradeDto> upgrade(
            @PathVariable String generationId,
            @RequestBody(required = false) UpgradeRequestDto body,
            HttpServletRequest request) {
        requireLocalMode();
        requireValidJobId(generationId);
        var result = upgradeService.upgrade(
                generationId,
                body == null ? null : body.directory(),
                body != null && Boolean.TRUE.equals(body.confirmed()),
                body == null ? null : body.decisions(),
                body == null || body.acknowledgedWarnings() == null ? List.of() : body.acknowledgedWarnings(),
                body == null ? null : body.clientRequestId(),
                actor(request),
                TraceContext.from(request));
        JsonNode diff = objectMapper.valueToTree(result.diff());
        JsonNode planDiff = result.planDiff() == null ? null : objectMapper.valueToTree(result.planDiff());
        JsonNode migrations = objectMapper.valueToTree(result.migrations());
        JobDto job = result.job() == null ? null : toDto(result.job());
        JsonNode write = result.write() == null ? null : objectMapper.valueToTree(result.write());
        List<DiagnosticDto> diagnostics =
                result.diagnostics().stream().map(this::toDiagnostic).toList();
        return ApiEnvelope.ok(
                new UpgradeDto(
                        result.mode(),
                        result.status(),
                        result.oldJobId(),
                        result.directory(),
                        diff,
                        planDiff,
                        migrations,
                        job,
                        write,
                        diagnostics),
                TraceContext.from(request));
    }

    @PostMapping("/{generationId}/drift")
    @Operation(
            summary = "Analyze drift between a generation job and a local project directory (local runtime mode)",
            description = "Read-only comparison of the directory with the job's generation report checksums:"
                    + " MODIFIED, DELETED and ADDED files are reported; identical files are only counted. Build,"
                    + " VCS, cache and backup directories and the generation report file itself are ignored."
                    + " Nothing is written or executed (V3.2).")
    public ApiEnvelope<JsonNode> drift(
            @PathVariable String generationId,
            @RequestBody(required = false) DriftRequestDto body,
            HttpServletRequest request) {
        requireLocalMode();
        requireValidJobId(generationId);
        var report = driftService.analyze(generationId, body == null ? null : body.directory());
        return ApiEnvelope.ok(objectMapper.valueToTree(report), TraceContext.from(request));
    }

    /** The acting account username from server-mode auth; local mode keeps the legacy operator. */
    private static String actor(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.username");
        return value == null ? "local-operator" : value.toString();
    }

    private void requireLocalMode() {
        if (!"local".equalsIgnoreCase(runtimeMode)) {
            throw new ForgeXException(
                    ApiErrorCode.FORBIDDEN,
                    "Writing to local directories requires local runtime mode; the authenticated local agent ships"
                            + " in a later release.");
        }
    }

    @GetMapping("/{generationId}/compare/{otherGenerationId}")
    @Operation(
            summary = "Compare the plan snapshots of two generation jobs",
            description = "Structural diff over the immutable plan snapshots: template, selected capabilities with"
                    + " their frozen configuration, Maven dependencies and output files (V1.2).")
    public ApiEnvelope<JsonNode> compare(
            @PathVariable String generationId, @PathVariable String otherGenerationId, HttpServletRequest request) {
        requireValidJobId(generationId);
        requireValidJobId(otherGenerationId);
        dev.forgex.core.generation.PlanSnapshotRecord left = snapshotRepository
                .findByJobId(generationId)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job not found."));
        dev.forgex.core.generation.PlanSnapshotRecord right = snapshotRepository
                .findByJobId(otherGenerationId)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job not found."));
        JsonNode diff;
        try {
            diff = objectMapper.valueToTree(dev.forgex.core.generation.PlanDiff.diff(
                    objectMapper.readTree(left.planJson()), objectMapper.readTree(right.planJson())));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "A stored plan snapshot is unreadable.", e);
        }
        return ApiEnvelope.ok(diff, TraceContext.from(request));
    }

    @GetMapping("/{generationId}/report")
    @Operation(summary = "Generation report")
    public ApiEnvelope<JsonNode> report(@PathVariable String generationId, HttpServletRequest request) {
        requireValidJobId(generationId);
        return ApiEnvelope.ok(jobService.report(generationId), TraceContext.from(request));
    }

    private JobDto toListDto(GenerationJobRecord record) {
        var artifact = artifactRepository.findPrimaryByJob(record.id()).orElse(null);
        String planHash = snapshotRepository
                .findByJobId(record.id())
                .map(dev.forgex.core.generation.PlanSnapshotRecord::planSha256)
                .orElse(null);
        return toDto(new dev.forgex.core.generation.GenerationJobResult(record, List.of(), false, artifact, planHash));
    }

    private JobDto toDto(dev.forgex.core.generation.GenerationJobResult result) {
        GenerationJobRecord job = result.job();
        var artifact = result.artifact();
        List<DiagnosticDto> diagnostics = result.diagnostics().isEmpty() && job.diagnosticsJson() != null
                ? parseDiagnostics(job.diagnosticsJson())
                : result.diagnostics().stream().map(this::toDiagnostic).toList();
        return new JobDto(
                job.id(),
                job.status(),
                job.templateId() == null ? null : new TemplateRefDto(job.templateId(), job.templateVersion()),
                job.templateId() == null ? null : new ProjectDto(job.projectGroupId(), job.projectArtifactId(), null),
                result.planHash(),
                job.errorCode(),
                job.errorMessage(),
                diagnostics,
                artifact == null
                        ? null
                        : new ArtifactDto(
                                artifact.fileName(),
                                artifact.sha256(),
                                artifact.sizeBytes(),
                                artifact.createdAt().toString(),
                                artifact.expiresAt().toString()),
                job.planSnapshotId() != null,
                job.reportStorageKey() != null,
                job.requestedBy(),
                job.createdAt().toString(),
                job.updatedAt().toString());
    }

    private List<DiagnosticDto> parseDiagnostics(String diagnosticsJson) {
        try {
            JsonNode array = objectMapper.readTree(diagnosticsJson).path("diagnostics");
            List<DiagnosticDto> items = new ArrayList<>();
            array.forEach(node -> items.add(new DiagnosticDto(
                    node.path("code").asText(),
                    node.path("severity").asText(),
                    node.path("message").asText(),
                    node.hasNonNull("impact") ? node.path("impact").asText() : null,
                    node.hasNonNull("remediation") ? node.path("remediation").asText() : null)));
            return items;
        } catch (java.io.IOException e) {
            return List.of();
        }
    }

    private DiagnosticDto toDiagnostic(dev.forgex.core.resolver.PlanDiagnostic diagnostic) {
        return new DiagnosticDto(
                diagnostic.code(),
                diagnostic.severity().name().toLowerCase(java.util.Locale.ROOT),
                diagnostic.message(),
                diagnostic.impact(),
                diagnostic.remediation());
    }

    private static void requireValidJobId(String generationId) {
        if (!dev.forgex.common.id.Ulids.isValid(generationId)) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Generation id must be a 26-character ULID.");
        }
    }

    private static PageRequest pageRequest(int page, int size) {
        try {
            return new PageRequest(page, size);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Page must be >= 1 and size between 1 and 200.");
        }
    }
}

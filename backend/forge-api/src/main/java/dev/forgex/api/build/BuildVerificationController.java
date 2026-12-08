package dev.forgex.api.build;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.build.BuildVerificationRecord;
import dev.forgex.core.build.BuildVerificationService;
import dev.forgex.core.generation.GenerationJobService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Build verification endpoints (ADR-016): explicit user action; never mutates the artifact. */
@RestController
@RequestMapping("/api/v1/generations/{generationId}")
@Tag(name = "Generation")
public class BuildVerificationController {

    private final BuildVerificationService verificationService;
    private final GenerationJobService jobService;

    public BuildVerificationController(BuildVerificationService verificationService, GenerationJobService jobService) {
        this.verificationService = verificationService;
        this.jobService = jobService;
    }

    public record VerificationDto(
            String id,
            String status,
            String commandProfile,
            Integer exitCode,
            Long durationMs,
            String startedAt,
            String finishedAt,
            String logExcerpt) {}

    @PostMapping("/verify-build")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Start build verification for a completed generation")
    public ApiEnvelope<VerificationDto> verify(@PathVariable String generationId, HttpServletRequest request) {
        requireValidUlid(generationId);
        byte[] zip = jobService.download(generationId);
        BuildVerificationRecord record =
                verificationService.verify(generationId, zip, "local-operator", TraceContext.from(request));
        return ApiEnvelope.ok(toDto(record, true), TraceContext.from(request));
    }

    @GetMapping("/build-verification")
    @Operation(summary = "Latest build verification for a generation")
    public ApiEnvelope<VerificationDto> latest(@PathVariable String generationId, HttpServletRequest request) {
        requireValidUlid(generationId);
        BuildVerificationRecord record = verificationService
                .latest(generationId)
                .orElseThrow(() -> new ForgeXException(
                        ApiErrorCode.NOT_FOUND, "No build verification exists for this generation."));
        return ApiEnvelope.ok(toDto(record, false), TraceContext.from(request));
    }

    private VerificationDto toDto(BuildVerificationRecord record, boolean includeLog) {
        String excerpt = "";
        if (includeLog && record.logStorageKey() != null) {
            String log = verificationService.log(record.logStorageKey());
            excerpt = log.length() <= 4_000 ? log : log.substring(0, 4_000) + "\n…";
        }
        return new VerificationDto(
                record.id(),
                record.status().name(),
                record.commandProfile(),
                record.exitCode(),
                record.durationMs(),
                record.startedAt() == null ? null : record.startedAt().toString(),
                record.finishedAt() == null ? null : record.finishedAt().toString(),
                excerpt);
    }

    private static void requireValidUlid(String id) {
        if (!dev.forgex.common.id.Ulids.isValid(id)) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Generation id must be a 26-character ULID.");
        }
    }
}

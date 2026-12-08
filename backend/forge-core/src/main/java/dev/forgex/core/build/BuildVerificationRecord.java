package dev.forgex.core.build;

import java.time.Instant;
import java.util.Objects;

/** One build verification attempt for a completed generation job. */
public record BuildVerificationRecord(
        String id,
        String jobId,
        BuildVerificationStatus status,
        String commandProfile,
        Integer exitCode,
        Long durationMs,
        String logStorageKey,
        Instant startedAt,
        Instant finishedAt,
        Instant createdAt) {

    public BuildVerificationRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(jobId, "jobId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(commandProfile, "commandProfile");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public boolean isTerminal() {
        return switch (status) {
            case PASSED, FAILED, TIMED_OUT, CANCELLED, REJECTED -> true;
            default -> false;
        };
    }
}

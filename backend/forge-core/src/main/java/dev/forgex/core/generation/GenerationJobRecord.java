package dev.forgex.core.generation;

import java.time.Instant;
import java.util.Objects;

/** One persisted generation job. Status transitions are append-only per service rules. */
public record GenerationJobRecord(
        String id,
        String status,
        String templateId,
        String templateVersion,
        String projectGroupId,
        String projectArtifactId,
        String specJson,
        String specSha256,
        String planSnapshotId,
        String clientRequestId,
        String errorCode,
        String errorMessage,
        String diagnosticsJson,
        String reportStorageKey,
        String requestedBy,
        Instant createdAt,
        Instant updatedAt) {

    public GenerationJobRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(specJson, "specJson");
        Objects.requireNonNull(specSha256, "specSha256");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (clientRequestId != null && clientRequestId.isBlank()) {
            clientRequestId = null;
        }
        if (errorCode != null && errorCode.isBlank()) {
            errorCode = null;
        }
        if (errorMessage != null && errorMessage.isBlank()) {
            errorMessage = null;
        }
    }
}

package dev.forgex.core.generation;

import java.time.Instant;
import java.util.Objects;

/** The generated ZIP artifact behind a completed job. */
public record GeneratedArtifactRecord(
        String id,
        String jobId,
        String fileName,
        String storageKey,
        String sha256,
        long sizeBytes,
        Instant expiresAt,
        boolean pinned,
        Instant createdAt) {

    public GeneratedArtifactRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(jobId, "jobId");
        Objects.requireNonNull(fileName, "fileName");
        Objects.requireNonNull(storageKey, "storageKey");
        Objects.requireNonNull(sha256, "sha256");
        Objects.requireNonNull(expiresAt, "expiresAt");
        Objects.requireNonNull(createdAt, "createdAt");
        if (sizeBytes < 0) {
            throw new IllegalArgumentException("sizeBytes must not be negative");
        }
    }

    public boolean expiredAt(Instant now) {
        return !pinned && now.isAfter(expiresAt);
    }
}

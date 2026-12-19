package dev.forgex.core.profile;

import java.time.Instant;
import java.util.Objects;

/** A saved project specification draft (wizard profile). The spec JSON is already validated. */
public record ProjectProfile(
        String id,
        String name,
        String specJson,
        String specSha256,
        Instant createdAt,
        Instant updatedAt,
        String ownerId) {

    public ProjectProfile {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(specJson, "specJson");
        Objects.requireNonNull(specSha256, "specSha256");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (ownerId != null && ownerId.isBlank()) {
            ownerId = null;
        }
    }

    /** Backward-compatible constructor for unowned profiles (local mode). */
    public ProjectProfile(
            String id, String name, String specJson, String specSha256, Instant createdAt, Instant updatedAt) {
        this(id, name, specJson, specSha256, createdAt, updatedAt, null);
    }
}

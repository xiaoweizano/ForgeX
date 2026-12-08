package dev.forgex.repository.migration;

import java.time.Instant;
import java.util.Objects;

/** A migration recorded as applied in the target database. */
public record AppliedMigration(int version, String label, String description, String checksum, Instant installedOn) {

    public AppliedMigration {
        if (version < 1) {
            throw new IllegalArgumentException("Applied migration version must be positive");
        }
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(checksum, "checksum");
        Objects.requireNonNull(installedOn, "installedOn");
    }
}

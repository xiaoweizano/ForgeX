package dev.forgex.repository.migration;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Result of a migration run. */
public record MigrationResult(int initialVersion, int currentVersion, List<AppliedMigration> applied) {

    public MigrationResult {
        if (initialVersion < 0 || currentVersion < initialVersion) {
            throw new IllegalArgumentException("Invalid migration version range");
        }
        applied = List.copyOf(Objects.requireNonNull(applied, "applied"));
    }

    /** Zero-padded schema version, for example {@code 001}. */
    public String schemaVersion() {
        return String.format(Locale.ROOT, "%03d", currentVersion);
    }
}

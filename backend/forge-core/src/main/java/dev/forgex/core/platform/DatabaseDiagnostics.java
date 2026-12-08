package dev.forgex.core.platform;

import java.util.Objects;

/** Database connectivity and schema diagnostics. */
public record DatabaseDiagnostics(DatabaseDialect dialect, String schemaVersion, boolean up) {

    public DatabaseDiagnostics {
        Objects.requireNonNull(dialect, "dialect");
    }
}

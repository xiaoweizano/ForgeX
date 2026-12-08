package dev.forgex.repository.dialect;

import dev.forgex.core.platform.DatabaseDialect;
import java.util.Locale;

/** Detects the supported database dialect from a JDBC URL without exposing the URL in errors. */
public final class JdbcUrlDialectDetector {

    private JdbcUrlDialectDetector() {}

    public static DatabaseDialect detect(String jdbcUrl) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new IllegalArgumentException("JDBC URL must not be blank");
        }
        String normalized = jdbcUrl.strip().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("jdbc:sqlite:")) {
            return DatabaseDialect.SQLITE;
        }
        if (normalized.startsWith("jdbc:postgresql:")) {
            return DatabaseDialect.POSTGRESQL;
        }
        throw new IllegalArgumentException("Unsupported JDBC URL scheme");
    }
}

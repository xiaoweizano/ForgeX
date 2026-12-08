package dev.forgex.repository.diagnostics;

import dev.forgex.core.platform.DatabaseDiagnostics;
import dev.forgex.core.platform.DatabaseDiagnosticsPort;
import dev.forgex.core.platform.DatabaseDialect;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** JDBC-backed database diagnostics. Never exposes SQL errors or connection strings to callers. */
public final class JdbcDatabaseDiagnosticsAdapter implements DatabaseDiagnosticsPort {

    private static final Logger log = LoggerFactory.getLogger(JdbcDatabaseDiagnosticsAdapter.class);

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcDatabaseDiagnosticsAdapter(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public DatabaseDiagnostics diagnose() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT 1")) {
                if (!resultSet.next()) {
                    return new DatabaseDiagnostics(dialect, null, false);
                }
            }
            String schemaVersion = null;
            try (ResultSet resultSet = statement.executeQuery("SELECT MAX(version) FROM schema_migration")) {
                if (resultSet.next()) {
                    int version = resultSet.getInt(1);
                    if (!resultSet.wasNull() && version > 0) {
                        schemaVersion = String.format(Locale.ROOT, "%03d", version);
                    }
                }
            }
            return new DatabaseDiagnostics(dialect, schemaVersion, true);
        } catch (SQLException e) {
            log.debug("Database diagnostics failed", e);
            return new DatabaseDiagnostics(dialect, null, false);
        }
    }
}

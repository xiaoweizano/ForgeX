package dev.forgex.repository.migration;

import dev.forgex.core.platform.DatabaseDialect;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Applies checksummed, ordered SQL migrations inside a single transaction.
 *
 * <p>The migration table is created by the runner, not by migration files. Applied migrations are
 * immutable: a checksum mismatch, an unknown applied version or a pending migration older than the
 * current schema version fails startup rather than silently diverging.
 */
public final class DatabaseMigrator {

    private static final Logger log = LoggerFactory.getLogger(DatabaseMigrator.class);
    private static final long POSTGRES_ADVISORY_LOCK_ID = 8246224160734321L;

    private final DataSource dataSource;
    private final DatabaseDialect dialect;
    private final MigrationSource migrationSource;
    private final Clock clock;

    public DatabaseMigrator(
            DataSource dataSource, DatabaseDialect dialect, MigrationSource migrationSource, Clock clock) {
        this.dataSource = dataSource;
        this.dialect = dialect;
        this.migrationSource = migrationSource;
        this.clock = clock;
    }

    public MigrationResult migrate() {
        try (Connection connection = dataSource.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                prepareConnection(connection);
                ensureMigrationTable(connection);
                if (dialect == DatabaseDialect.POSTGRESQL) {
                    acquirePostgresLock(connection);
                }

                Map<Integer, AppliedMigration> applied = loadApplied(connection);
                List<Migration> migrations = new ArrayList<>(migrationSource.load(dialect));
                migrations.sort(Comparator.comparingInt(Migration::version));

                validateApplied(applied, migrations);
                int initialVersion = applied.keySet().stream()
                        .mapToInt(Integer::intValue)
                        .max()
                        .orElse(0);
                int maxApplied = applied.keySet().stream()
                        .mapToInt(Integer::intValue)
                        .max()
                        .orElse(0);

                List<AppliedMigration> newlyApplied = new ArrayList<>();
                for (Migration migration : migrations) {
                    if (applied.containsKey(migration.version())) {
                        continue;
                    }
                    if (migration.version() < maxApplied) {
                        throw new MigrationException("Out-of-order migration V"
                                + migration.label()
                                + " is older than the current schema version");
                    }
                    apply(connection, migration);
                    AppliedMigration record = new AppliedMigration(
                            migration.version(),
                            migration.label(),
                            migration.description(),
                            migration.checksum(),
                            clock.instant());
                    insertApplied(connection, record);
                    newlyApplied.add(record);
                    log.info("Applied migration V{} {}", migration.label(), migration.description());
                }

                connection.commit();
                int currentVersion =
                        migrations.stream().mapToInt(Migration::version).max().orElse(initialVersion);
                return new MigrationResult(initialVersion, currentVersion, newlyApplied);
            } catch (RuntimeException | SQLException e) {
                safeRollback(connection);
                if (e instanceof MigrationException migrationException) {
                    throw migrationException;
                }
                throw new MigrationException("Database migration failed", e);
            } finally {
                safeRestoreAutoCommit(connection, originalAutoCommit);
            }
        } catch (SQLException e) {
            throw new MigrationException("Could not open a database connection for migration", e);
        }
    }

    private void prepareConnection(Connection connection) throws SQLException {
        if (dialect == DatabaseDialect.SQLITE) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
        }
    }

    private void ensureMigrationTable(Connection connection) throws SQLException {
        String ddl = switch (dialect) {
            case SQLITE -> """
              CREATE TABLE IF NOT EXISTS schema_migration (
                version INTEGER NOT NULL PRIMARY KEY,
                version_label TEXT NOT NULL UNIQUE,
                description TEXT NOT NULL,
                checksum TEXT NOT NULL,
                installed_on TEXT NOT NULL
              )
              """;
            case POSTGRESQL -> """
              CREATE TABLE IF NOT EXISTS schema_migration (
                version INTEGER NOT NULL PRIMARY KEY,
                version_label TEXT NOT NULL UNIQUE,
                description TEXT NOT NULL,
                checksum TEXT NOT NULL,
                installed_on TIMESTAMPTZ NOT NULL
              )
              """;
        };
        try (Statement statement = connection.createStatement()) {
            statement.execute(ddl);
        }
    }

    private void acquirePostgresLock(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_advisory_xact_lock(?)")) {
            statement.setLong(1, POSTGRES_ADVISORY_LOCK_ID);
            try (ResultSet ignored = statement.executeQuery()) {
                // The lock is held until the surrounding transaction commits or rolls back.
            }
        }
    }

    private Map<Integer, AppliedMigration> loadApplied(Connection connection) throws SQLException {
        Map<Integer, AppliedMigration> applied = new HashMap<>();
        String sql = "SELECT version, version_label, description, checksum, installed_on"
                + " FROM schema_migration ORDER BY version";
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            while (resultSet.next()) {
                AppliedMigration migration = new AppliedMigration(
                        resultSet.getInt("version"),
                        resultSet.getString("version_label"),
                        resultSet.getString("description"),
                        resultSet.getString("checksum"),
                        readInstant(resultSet, "installed_on"));
                applied.put(migration.version(), migration);
            }
        }
        return applied;
    }

    private Instant readInstant(ResultSet resultSet, String column) throws SQLException {
        Object value = resultSet.getObject(column);
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof String text) {
            return Instant.parse(text);
        }
        throw new MigrationException("Unsupported installed_on value type: " + value);
    }

    private void validateApplied(Map<Integer, AppliedMigration> applied, List<Migration> migrations) {
        Map<Integer, Migration> available = new HashMap<>();
        for (Migration migration : migrations) {
            available.put(migration.version(), migration);
        }
        for (AppliedMigration appliedMigration : applied.values()) {
            Migration migration = available.get(appliedMigration.version());
            if (migration == null) {
                throw new MigrationException("Applied migration V"
                        + appliedMigration.label()
                        + " is not present in this application version");
            }
            if (!migration.checksum().equals(appliedMigration.checksum())) {
                throw new MigrationException("Checksum mismatch for applied migration V"
                        + appliedMigration.label()
                        + "; migrations are immutable");
            }
        }
    }

    private void apply(Connection connection, Migration migration) throws SQLException {
        List<String> statements = SqlScriptSplitter.split(migration.sql());
        if (statements.isEmpty()) {
            throw new MigrationException("Migration V" + migration.label() + " contains no statements");
        }
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private void insertApplied(Connection connection, AppliedMigration migration) throws SQLException {
        String sql = "INSERT INTO schema_migration (version, version_label, description, checksum, installed_on)"
                + " VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, migration.version());
            statement.setString(2, migration.label());
            statement.setString(3, migration.description());
            statement.setString(4, migration.checksum());
            if (dialect == DatabaseDialect.SQLITE) {
                statement.setString(5, migration.installedOn().toString());
            } else {
                statement.setObject(5, OffsetDateTime.ofInstant(migration.installedOn(), ZoneOffset.UTC));
            }
            statement.executeUpdate();
        }
    }

    private static void safeRollback(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            log.warn("Failed to roll back database migration transaction", rollbackFailure);
        }
    }

    private static void safeRestoreAutoCommit(Connection connection, boolean autoCommit) {
        try {
            connection.setAutoCommit(autoCommit);
        } catch (SQLException failure) {
            log.warn("Failed to restore auto-commit state after migration", failure);
        }
    }
}

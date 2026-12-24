package dev.forgex.repository.migration;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.platform.DatabaseDialect;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

/**
 * Release drill (V3.3, ADR-047): the platform's database migrations are forward-only, so rollback
 * is a backup/restore procedure. This automated SQLite drill demonstrates the documented runbook:
 * apply migrations up to V010, back up the database file, upgrade to V011 (table rebuild), restore
 * the backup, and re-apply the upgrade — verifying data preservation and that the restored
 * database migrates forward cleanly again.
 */
class MigrationRollbackDrillTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-24T08:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void sqliteBackupUpgradeRestoreAndReapplyPreservesData() throws Exception {
        Path database = tempDir.resolve("forgex-drill.db");
        Path backupFile = tempDir.resolve("forgex-drill.backup.db");
        DataSource dataSource = sqliteDataSource(database);
        List<Migration> allMigrations = new ClasspathMigrationSource().load(DatabaseDialect.SQLITE);
        MigrationSource preUpgradeSource = dialect -> allMigrations.stream()
                .filter(migration -> migration.version() <= 10)
                .toList();

        // Baseline: the database is at V010 and carries representative platform data.
        MigrationResult baseline =
                new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, preUpgradeSource, CLOCK).migrate();
        assertThat(baseline.initialVersion()).isZero();
        assertThat(baseline.currentVersion()).isEqualTo(10);
        assertThat(baseline.applied()).hasSize(10);
        try (Connection connection = dataSource.getConnection()) {
            execute(
                    connection,
                    "INSERT INTO platform_setting (setting_key, setting_value, updated_at)"
                            + " VALUES ('drill.key', 'before-upgrade', '2026-12-24T08:00:00Z')");
            execute(
                    connection,
                    "INSERT INTO package_source (id, instance_id, package_type, source_type, created_at)"
                            + " VALUES ('src-drill', 'pkg-drill', 'template', 'UPLOAD', '2026-12-24T08:00:00Z')");
        }

        // Backup: with the application stopped, the SQLite database file is copied aside.
        Files.copy(database, backupFile);

        // Upgrade: apply the pending migration(s) to the current schema version.
        MigrationResult upgraded = new DatabaseMigrator(
                        dataSource, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK)
                .migrate();
        assertThat(upgraded.initialVersion()).isEqualTo(10);
        assertThat(upgraded.currentVersion()).isEqualTo(11);
        assertThat(upgraded.applied()).hasSize(1);
        assertThat(upgraded.applied().get(0).version()).isEqualTo(11);
        assertThat(upgraded.schemaVersion()).isEqualTo("011");
        try (Connection connection = dataSource.getConnection()) {
            // V011 rebuilt package_source to accept REGISTRY and copied existing rows over.
            execute(
                    connection,
                    "INSERT INTO package_source (id, instance_id, package_type, source_type, created_at)"
                            + " VALUES ('src-drill-registry', 'pkg-drill', 'template', 'REGISTRY',"
                            + " '2026-12-24T08:00:00Z')");
            assertThat(queryInt(connection, "SELECT COUNT(*) FROM package_source"))
                    .isEqualTo(2);
            assertThat(queryString(
                            connection, "SELECT setting_value FROM platform_setting WHERE setting_key = 'drill.key'"))
                    .isEqualTo("before-upgrade");
        }

        // Rollback: replace the live database file with the backup (forward-only migrations).
        Files.copy(backupFile, database, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        deleteIfExists(Path.of(database + "-journal"));
        deleteIfExists(Path.of(database + "-wal"));
        deleteIfExists(Path.of(database + "-shm"));

        // Restored state: the schema is back at V010 and post-upgrade rows are gone.
        try (Connection connection = sqliteDataSource(database).getConnection()) {
            assertThat(queryInt(connection, "SELECT COUNT(*) FROM schema_migration"))
                    .isEqualTo(10);
            assertThat(queryInt(connection, "SELECT COUNT(*) FROM package_source"))
                    .isEqualTo(1);
            assertThat(queryString(connection, "SELECT source_type FROM package_source WHERE id = 'src-drill'"))
                    .isEqualTo("UPLOAD");
            assertThat(queryString(
                            connection, "SELECT setting_value FROM platform_setting WHERE setting_key = 'drill.key'"))
                    .isEqualTo("before-upgrade");
        }

        // Re-apply: the restored database migrates forward cleanly and stays idempotent.
        DataSource restored = sqliteDataSource(database);
        MigrationResult reapplied =
                new DatabaseMigrator(restored, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK).migrate();
        assertThat(reapplied.initialVersion()).isEqualTo(10);
        assertThat(reapplied.currentVersion()).isEqualTo(11);
        assertThat(reapplied.applied()).hasSize(1);
        assertThat(reapplied.applied().get(0).version()).isEqualTo(11);

        MigrationResult idempotent =
                new DatabaseMigrator(restored, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK).migrate();
        assertThat(idempotent.initialVersion()).isEqualTo(11);
        assertThat(idempotent.currentVersion()).isEqualTo(11);
        assertThat(idempotent.applied()).isEmpty();
        try (Connection connection = restored.getConnection()) {
            assertThat(queryInt(connection, "SELECT COUNT(*) FROM package_source"))
                    .isEqualTo(1);
        }
    }

    private DataSource sqliteDataSource(Path database) {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        String path = database.toAbsolutePath().toString().replace('\\', '/');
        dataSource.setUrl("jdbc:sqlite:" + path + "?busy_timeout=5000&foreign_keys=true");
        return dataSource;
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.executeUpdate();
        }
    }

    private static int queryInt(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private static String queryString(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            resultSet.next();
            return resultSet.getString(1);
        }
    }

    private static void deleteIfExists(Path path) throws IOException {
        Files.deleteIfExists(path);
    }
}

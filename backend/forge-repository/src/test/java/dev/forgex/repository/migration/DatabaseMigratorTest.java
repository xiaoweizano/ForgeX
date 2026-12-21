package dev.forgex.repository.migration;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.repository.diagnostics.JdbcDatabaseDiagnosticsAdapter;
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

class DatabaseMigratorTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T08:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void appliesClasspathMigrationsAndIsIdempotent() throws SQLException {
        DataSource dataSource = sqliteDataSource();
        DatabaseMigrator migrator =
                new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK);

        MigrationResult first = migrator.migrate();

        assertThat(first.initialVersion()).isZero();
        assertThat(first.currentVersion()).isEqualTo(10);
        assertThat(first.schemaVersion()).isEqualTo("010");
        assertThat(first.applied()).hasSize(10);
        assertThat(tableExists(dataSource, "template_package")).isTrue();
        assertThat(tableExists(dataSource, "generation_job")).isTrue();
        assertThat(tableExists(dataSource, "schema_migration")).isTrue();
        assertThat(tableExists(dataSource, "package_reviews")).isTrue();

        MigrationResult second = migrator.migrate();

        assertThat(second.initialVersion()).isEqualTo(10);
        assertThat(second.currentVersion()).isEqualTo(10);
        assertThat(second.applied()).isEmpty();
    }

    @Test
    void rejectsChangedChecksumForAppliedMigration() {
        DataSource dataSource = sqliteDataSource();
        new DatabaseMigrator(
                        dataSource, DatabaseDialect.SQLITE, source(migration(1, "CREATE TABLE t (id INTEGER)")), CLOCK)
                .migrate();

        DatabaseMigrator changed = new DatabaseMigrator(
                dataSource, DatabaseDialect.SQLITE, source(migration(1, "CREATE TABLE t (id TEXT)")), CLOCK);

        assertThatThrownBy(changed::migrate)
                .isInstanceOf(MigrationException.class)
                .hasMessageContaining("Checksum mismatch");
    }

    @Test
    void rejectsAppliedMigrationMissingFromApplication() {
        DataSource dataSource = sqliteDataSource();
        new DatabaseMigrator(
                        dataSource, DatabaseDialect.SQLITE, source(migration(1, "CREATE TABLE t (id INTEGER)")), CLOCK)
                .migrate();

        DatabaseMigrator missing = new DatabaseMigrator(
                dataSource, DatabaseDialect.SQLITE, source(migration(2, "CREATE TABLE u (id INTEGER)")), CLOCK);

        assertThatThrownBy(missing::migrate)
                .isInstanceOf(MigrationException.class)
                .hasMessageContaining("not present");
    }

    @Test
    void rollsBackTheWholeMigrationSetOnFailure() throws SQLException {
        DataSource dataSource = sqliteDataSource();
        DatabaseMigrator failing = new DatabaseMigrator(
                dataSource,
                DatabaseDialect.SQLITE,
                source(migration(1, "CREATE TABLE should_vanish (id INTEGER); NOT VALID SQL;")),
                CLOCK);

        assertThatThrownBy(failing::migrate).isInstanceOf(MigrationException.class);
        assertThat(tableExists(dataSource, "should_vanish")).isFalse();
        assertThat(tableExists(dataSource, "schema_migration")).isFalse();
    }

    @Test
    void rejectsOutOfOrderMigrations() {
        DataSource dataSource = sqliteDataSource();
        Migration versionTwo = migration(2, "CREATE TABLE v2 (id INTEGER)");
        new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, source(versionTwo), CLOCK).migrate();

        DatabaseMigrator outOfOrder = new DatabaseMigrator(
                dataSource,
                DatabaseDialect.SQLITE,
                source(migration(1, "CREATE TABLE v1 (id INTEGER)"), versionTwo),
                CLOCK);

        assertThatThrownBy(outOfOrder::migrate)
                .isInstanceOf(MigrationException.class)
                .hasMessageContaining("Out-of-order");
    }

    @Test
    void diagnosticsReportSchemaVersionAndFailureStates() {
        DataSource dataSource = sqliteDataSource();
        JdbcDatabaseDiagnosticsAdapter diagnostics =
                new JdbcDatabaseDiagnosticsAdapter(dataSource, DatabaseDialect.SQLITE);

        assertThat(diagnostics.diagnose().up()).isFalse();

        new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK).migrate();

        assertThat(diagnostics.diagnose().up()).isTrue();
        assertThat(diagnostics.diagnose().schemaVersion()).isEqualTo("010");
    }

    private DataSource sqliteDataSource() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        String path = tempDir.resolve("test.db").toAbsolutePath().toString().replace('\\', '/');
        dataSource.setUrl("jdbc:sqlite:" + path + "?busy_timeout=5000&foreign_keys=true");
        return dataSource;
    }

    private static MigrationSource source(Migration... migrations) {
        List<Migration> list = List.of(migrations);
        return dialect -> list;
    }

    private static Migration migration(int version, String sql) {
        String checksum = ClasspathMigrationSource.sha256(sql.getBytes(UTF_8));
        return new Migration(
                version, String.format("%03d", version), "test migration", "V" + version + ".sql", sql, checksum);
    }

    private static boolean tableExists(DataSource dataSource, String name) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?")) {
            statement.setString(1, name);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getInt(1) > 0;
            }
        }
    }
}

package dev.forgex.repository.migration;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.repository.diagnostics.JdbcDatabaseDiagnosticsAdapter;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class PostgresMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Test
    void appliesPostgresMigrationsAndReportsDiagnostics() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());

        DatabaseMigrator migrator = new DatabaseMigrator(
                dataSource, DatabaseDialect.POSTGRESQL, new ClasspathMigrationSource(), Clock.systemUTC());

        MigrationResult result = migrator.migrate();

        assertThat(result.schemaVersion()).isEqualTo("001");
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables"
                        + " WHERE table_schema = 'public'"
                        + " AND table_name IN ('template_package', 'generation_job', 'audit_event')")) {
            assertThat(resultSet.next()).isTrue();
            assertThat(resultSet.getInt(1)).isEqualTo(3);
        }

        JdbcDatabaseDiagnosticsAdapter diagnostics =
                new JdbcDatabaseDiagnosticsAdapter(dataSource, DatabaseDialect.POSTGRESQL);
        assertThat(diagnostics.diagnose().up()).isTrue();
        assertThat(diagnostics.diagnose().schemaVersion()).isEqualTo("001");

        MigrationResult second = migrator.migrate();
        assertThat(second.applied()).isEmpty();
    }
}

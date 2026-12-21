package dev.forgex.repository.migration;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.platform.DatabaseDialect;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClasspathMigrationSourceTest {

    private final ClasspathMigrationSource source = new ClasspathMigrationSource();

    @Test
    void loadsSqliteMigrationsWithChecksumsAndSql() {
        List<Migration> migrations = source.load(DatabaseDialect.SQLITE);

        assertThat(migrations).hasSize(11);
        var migration = migrations.get(0);
        assertThat(migrations).extracting("version").containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11);
        assertThat(migration.label()).isEqualTo("001");
        assertThat(migration.checksum()).matches("^[a-f0-9]{64}$");
        assertThat(migration.sql()).contains("CREATE TABLE template_package");
        assertThat(migrations.get(6).sql()).contains("requested_by");
        assertThat(migrations.get(7).sql()).contains("visibility");
        assertThat(migrations.get(8).sql()).contains("OFFLINE_CATALOG");
        assertThat(migrations.get(9).sql()).contains("package_reviews");
        assertThat(migrations.get(10).sql()).contains("REGISTRY");
    }

    @Test
    void loadsPostgresqlMigrations() {
        List<Migration> migrations = source.load(DatabaseDialect.POSTGRESQL);

        assertThat(migrations).hasSize(11);
        assertThat(migrations.get(0).sql()).contains("TIMESTAMPTZ", "JSONB");
        assertThat(migrations.get(1).sql()).contains("JSONB", "capabilities_json");
        assertThat(migrations.get(2).sql()).contains("report_storage_key");
        assertThat(migrations.get(6).sql()).contains("requested_by");
        assertThat(migrations.get(7).sql()).contains("visibility");
        assertThat(migrations.get(8).sql()).contains("OFFLINE_CATALOG");
        assertThat(migrations.get(9).sql()).contains("package_reviews");
        assertThat(migrations.get(10).sql()).contains("REGISTRY");
    }
}

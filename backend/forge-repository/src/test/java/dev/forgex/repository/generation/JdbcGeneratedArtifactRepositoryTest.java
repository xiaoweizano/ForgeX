package dev.forgex.repository.generation;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.generation.GeneratedArtifactRecord;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.repository.migration.ClasspathMigrationSource;
import dev.forgex.repository.migration.DatabaseMigrator;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class JdbcGeneratedArtifactRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    private JdbcGeneratedArtifactRepository artifacts;

    @BeforeEach
    void setUp() {
        DataSource dataSource = sqliteDataSource();
        new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK).migrate();
        artifacts = new JdbcGeneratedArtifactRepository(dataSource, DatabaseDialect.SQLITE);
    }

    @Test
    void findsOnlyExpiredArtifactsInExpiryOrder() {
        artifacts.insert(artifact("01A", "01J", NOW.minusSeconds(120)));
        artifacts.insert(artifact("01B", "01K", NOW.plusSeconds(120)));
        artifacts.insert(artifact("01C", "01L", NOW.minusSeconds(10)));

        var expired = artifacts.findExpiredBefore(NOW, 10);

        assertThat(expired).extracting(GeneratedArtifactRecord::id).containsExactly("01A", "01C");
    }

    @Test
    void deleteByIdRemovesTheRow() {
        artifacts.insert(artifact("01A", "01J", NOW.minusSeconds(120)));
        artifacts.insert(artifact("01B", "01K", NOW.plusSeconds(120)));

        assertThat(artifacts.deleteById("01A")).isTrue();
        assertThat(artifacts.findPrimaryByJob("01J")).isEmpty();
        assertThat(artifacts.deleteById("01A")).isFalse();
        assertThat(artifacts.findPrimaryByJob("01K")).isPresent();
    }

    private GeneratedArtifactRecord artifact(String id, String jobId, Instant expiresAt) {
        return new GeneratedArtifactRecord(
                id, jobId, id + ".zip", "artifacts/" + id + ".zip", "aa", 10, expiresAt, false, NOW);
    }

    private DataSource sqliteDataSource() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:"
                + tempDir.resolve("artifacts.db").toAbsolutePath().toString().replace('\\', '/'));
        return dataSource;
    }
}

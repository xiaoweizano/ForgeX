package dev.forgex.repository.profile;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.profile.ProjectProfile;
import dev.forgex.core.shared.PageRequest;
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

class JdbcProjectProfileRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    private JdbcProjectProfileRepository profiles;

    @BeforeEach
    void setUp() {
        DataSource dataSource = sqliteDataSource();
        new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK).migrate();
        profiles = new JdbcProjectProfileRepository(dataSource, DatabaseDialect.SQLITE);
    }

    @Test
    void insertFindAndListOrdersByUpdatedAtDescending() {
        profiles.insert(profile("01A", "first", "{}", NOW));
        profiles.insert(profile("01B", "second", "{}", NOW.plusSeconds(60)));

        var loaded = profiles.findById("01A").orElseThrow();
        assertThat(loaded.name()).isEqualTo("first");
        assertThat(loaded.specJson()).isEqualTo("{}");
        assertThat(loaded.specSha256()).isEqualTo("44136fa355b3678a1146ad16f7e8649e94fb4fc21fe77e8310c060f61caaff8a");
        assertThat(loaded.createdAt()).isEqualTo(NOW);

        var page = profiles.list(new PageRequest(1, 20));
        assertThat(page.totalItems()).isEqualTo(2);
        assertThat(page.items()).extracting(ProjectProfile::name).containsExactly("second", "first");

        assertThat(profiles.list(new PageRequest(2, 1)).items())
                .extracting(ProjectProfile::name)
                .containsExactly("first");
    }

    @Test
    void updateChangesNameAndSpecButKeepsCreatedAt() {
        profiles.insert(profile("01A", "draft", "{\"v\":1}", NOW));

        profiles.update(new ProjectProfile("01A", "renamed", "{\"v\":2}", "abc", NOW, NOW.plusSeconds(30)));

        var loaded = profiles.findById("01A").orElseThrow();
        assertThat(loaded.name()).isEqualTo("renamed");
        assertThat(loaded.specJson()).isEqualTo("{\"v\":2}");
        assertThat(loaded.specSha256()).isEqualTo("abc");
        assertThat(loaded.createdAt()).isEqualTo(NOW);
        assertThat(loaded.updatedAt()).isEqualTo(NOW.plusSeconds(30));
    }

    @Test
    void existsByNameFindsExactMatchesOnly() {
        profiles.insert(profile("01A", "secure-service", "{}", NOW));
        assertThat(profiles.existsByName("secure-service")).isTrue();
        assertThat(profiles.existsByName("Secure-Service")).isFalse();
        assertThat(profiles.existsByName("missing")).isFalse();
    }

    @Test
    void deleteRemovesOnlyTheTargetProfile() {
        profiles.insert(profile("01A", "one", "{}", NOW));
        profiles.insert(profile("01B", "two", "{}", NOW));

        assertThat(profiles.deleteById("01A")).isTrue();
        assertThat(profiles.findById("01A")).isEmpty();
        assertThat(profiles.findById("01B")).isPresent();
        assertThat(profiles.deleteById("01A")).isFalse();
    }

    private ProjectProfile profile(String id, String name, String specJson, Instant at) {
        String sha256 = dev.forgex.common.hash.Sha256.hex(specJson);
        return new ProjectProfile(id, name, specJson, sha256, at, at);
    }

    private DataSource sqliteDataSource() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:"
                + tempDir.resolve("profiles.db").toAbsolutePath().toString().replace('\\', '/'));
        return dataSource;
    }
}

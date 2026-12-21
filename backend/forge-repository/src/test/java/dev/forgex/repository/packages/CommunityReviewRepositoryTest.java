package dev.forgex.repository.packages;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.packages.CommunityReview;
import dev.forgex.core.packages.PackageType;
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

/** V2.2 community reviews: JDBC upsert, listing, stats and deletion over migrated SQLite. */
class CommunityReviewRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    private JdbcCommunityReviewRepository reviews;

    @BeforeEach
    void setUp() {
        DataSource dataSource = sqliteDataSource();
        new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK).migrate();
        reviews = new JdbcCommunityReviewRepository(dataSource, DatabaseDialect.SQLITE);
    }

    @Test
    void upsertReplacesTheAuthorsReviewPerPackage() {
        reviews.upsert(review("r1", PackageType.PROVIDER, "org.example.auth", "alice", 5, "Great.", NOW));
        reviews.upsert(review(
                "r2", PackageType.PROVIDER, "org.example.auth", "alice", 3, "Average.", NOW, NOW.plusSeconds(60)));

        var stored =
                reviews.find(PackageType.PROVIDER, "org.example.auth", "alice").orElseThrow();
        assertThat(stored.id()).isEqualTo("r2");
        assertThat(stored.rating()).isEqualTo(3);
        assertThat(stored.createdAt()).isEqualTo(NOW);
        assertThat(stored.updatedAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(reviews.findById("r1")).isEmpty();
    }

    @Test
    void listsNewestFirstAndDeletesById() {
        reviews.upsert(review("r1", PackageType.PROVIDER, "org.example.auth", "alice", 5, null, NOW));
        reviews.upsert(
                review("r2", PackageType.PROVIDER, "org.example.auth", "bob", 2, null, NOW, NOW.plusSeconds(120)));
        reviews.upsert(review("r3", PackageType.TEMPLATE, "org.example.auth", "alice", 4, null, NOW));

        assertThat(reviews.listByPackage(PackageType.PROVIDER, "org.example.auth"))
                .extracting(CommunityReview::author)
                .containsExactly("bob", "alice");
        assertThat(reviews.listByPackage(PackageType.TEMPLATE, "org.example.auth"))
                .extracting(CommunityReview::author)
                .containsExactly("alice");

        assertThat(reviews.deleteById("r1")).isTrue();
        assertThat(reviews.deleteById("r1")).isFalse();
        assertThat(reviews.find(PackageType.PROVIDER, "org.example.auth", "alice"))
                .isEmpty();
    }

    @Test
    void statsGroupByPackageAndType() {
        reviews.upsert(review("r1", PackageType.PROVIDER, "org.example.auth", "alice", 5, null, NOW));
        reviews.upsert(review("r2", PackageType.PROVIDER, "org.example.auth", "bob", 2, null, NOW));
        reviews.upsert(review("r3", PackageType.PROVIDER, "org.example.other", "alice", 4, null, NOW));
        reviews.upsert(review("r4", PackageType.TEMPLATE, "org.example.auth", "alice", 4, null, NOW));

        var providerStats = reviews.stats(PackageType.PROVIDER);
        assertThat(providerStats).containsOnlyKeys("org.example.auth", "org.example.other");
        assertThat(providerStats.get("org.example.auth").count()).isEqualTo(2);
        assertThat(providerStats.get("org.example.auth").average()).isEqualTo(3.5);

        assertThat(reviews.statsFor(PackageType.TEMPLATE, "org.example.auth").count())
                .isEqualTo(1);
        assertThat(reviews.statsFor(PackageType.PROVIDER, "org.example.unknown").count())
                .isZero();
    }

    private static CommunityReview review(
            String id, PackageType type, String packageId, String author, int rating, String comment, Instant at) {
        return review(id, type, packageId, author, rating, comment, at, at);
    }

    private static CommunityReview review(
            String id,
            PackageType type,
            String packageId,
            String author,
            int rating,
            String comment,
            Instant createdAt,
            Instant updatedAt) {
        return new CommunityReview(
                id, type, packageId, author, rating, comment == null ? "" : comment, createdAt, updatedAt);
    }

    private DataSource sqliteDataSource() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        String path = tempDir.resolve("test.db").toAbsolutePath().toString().replace('\\', '/');
        dataSource.setUrl("jdbc:sqlite:" + path + "?busy_timeout=5000&foreign_keys=true");
        return dataSource;
    }
}

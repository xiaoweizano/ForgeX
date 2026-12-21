package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.ports.CommunityReviewRepository;
import dev.forgex.core.packages.ports.CommunityReviewRepository.RatingStats;
import dev.forgex.core.resolver.TestRepositories;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.2 community reviews: validation, upsert, own delete, moderation and rating stats. */
class CommunityReviewServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);

    private final TestRepositories repositories = new TestRepositories();
    private final Map<String, CommunityReview> reviews = new LinkedHashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private CommunityReviewService service;
    private int sequence;

    @BeforeEach
    void setUp() {
        repositories.installProvider(TestRepositories.providerRecord("""
                {"id":"org.example.auth","version":"1.0.0","name":"Example Auth","description":"Example.",
                 "license":"Apache-2.0","category":"identity","minimumForgeXVersion":"0.1.0",
                 "capabilities":[{"id":"authentication","features":[]}],
                 "generation":{"contributions":[],"scaffolding":[]}}
                """));
        AuditEventRepository auditRepository = new AuditEventRepository() {
            @Override
            public void append(AuditEvent event) {
                audit.add(event);
            }

            @Override
            public dev.forgex.core.shared.Page<AuditEvent> list(
                    dev.forgex.core.shared.PageRequest request, String q, String eventType, String actor) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int deleteOlderThan(Instant cutoff) {
                throw new UnsupportedOperationException();
            }
        };
        service = new CommunityReviewService(
                new InMemoryReviews(),
                repositories.providerRepository(),
                repositories.templateRepository(),
                auditRepository,
                () -> "REVIEW" + ++sequence,
                CLOCK);
    }

    @Test
    void membersUpsertAndReplaceTheirOwnReview() {
        CommunityReview first =
                service.upsert(PackageType.PROVIDER, "org.example.auth", "alice", 5, "Great docs.", "alice", "t1");
        CommunityReview second = service.upsert(
                PackageType.PROVIDER, "org.example.auth", "alice", 3, "Actually average.", "alice", "t2");

        assertThat(second.id()).isNotEqualTo(first.id());
        // One review per account per package, keeping the original creation timestamp.
        assertThat(service.list(PackageType.PROVIDER, "org.example.auth")).hasSize(1);
        assertThat(service.list(PackageType.PROVIDER, "org.example.auth").get(0))
                .usingRecursiveComparison()
                .isEqualTo(second);
        assertThat(second.createdAt()).isEqualTo(first.createdAt());

        RatingStats stats = service.statsFor(PackageType.PROVIDER, "org.example.auth");
        assertThat(stats.count()).isEqualTo(1);
        assertThat(stats.average()).isEqualTo(3.0);
        assertThat(audit)
                .extracting(AuditEvent::eventType)
                .containsExactly("package.review.save", "package.review.save");
    }

    @Test
    void reviewValidationRejectsBadInputAndUnknownPackages() {
        assertThatThrownBy(
                        () -> service.upsert(PackageType.PROVIDER, "org.example.auth", "alice", 0, null, "alice", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("rating");
        assertThatThrownBy(
                        () -> service.upsert(PackageType.PROVIDER, "org.example.auth", "alice", 6, null, "alice", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("rating");
        assertThatThrownBy(() -> service.upsert(
                        PackageType.PROVIDER, "org.example.auth", "alice", 4, "x".repeat(1001), "alice", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("comment");
        assertThatThrownBy(() ->
                        service.upsert(PackageType.PROVIDER, "org.example.missing", "alice", 4, null, "alice", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Unknown provider package");
        assertThatThrownBy(() -> service.upsert(PackageType.PROVIDER, "org.example.auth", "  ", 4, null, "alice", null))
                .isInstanceOf(ForgeXException.class);
    }

    @Test
    void membersDeleteOnlyTheirOwnReview() {
        service.upsert(PackageType.PROVIDER, "org.example.auth", "alice", 5, "Solid.", "alice", "t1");
        service.upsert(PackageType.PROVIDER, "org.example.auth", "bob", 2, "Meh.", "bob", "t2");

        assertThat(service.deleteOwn(PackageType.PROVIDER, "org.example.auth", "alice", "alice", "t3"))
                .isTrue();
        assertThat(service.list(PackageType.PROVIDER, "org.example.auth"))
                .extracting(CommunityReview::author)
                .containsExactly("bob");
        assertThat(service.deleteOwn(PackageType.PROVIDER, "org.example.auth", "alice", "alice", "t4"))
                .isFalse();
        assertThat(audit).extracting(AuditEvent::eventType).contains("package.review.delete");
    }

    @Test
    void moderationRemovesAnyReviewAndIsAudited() {
        CommunityReview review =
                service.upsert(PackageType.PROVIDER, "org.example.auth", "alice", 1, "Spam.", "alice", "t1");

        assertThat(service.moderate(review.id(), "admin", "t2")).isTrue();
        assertThat(service.list(PackageType.PROVIDER, "org.example.auth")).isEmpty();
        assertThat(service.statsFor(PackageType.PROVIDER, "org.example.auth").count())
                .isZero();
        assertThat(service.moderate("missing", "admin", "t3")).isFalse();
        assertThat(audit)
                .extracting(AuditEvent::eventType)
                .containsExactly("package.review.save", "package.review.moderate");
    }

    @Test
    void statsCoverOnlyReviewedPackages() {
        service.upsert(PackageType.PROVIDER, "org.example.auth", "alice", 4, null, "alice", "t1");
        service.upsert(PackageType.PROVIDER, "org.example.auth", "bob", 2, null, "bob", "t2");

        Map<String, RatingStats> stats =
                service.statsFor(PackageType.PROVIDER, List.of("org.example.auth", "org.example.other"));
        assertThat(stats).containsOnlyKeys("org.example.auth");
        assertThat(stats.get("org.example.auth").count()).isEqualTo(2);
        assertThat(stats.get("org.example.auth").average()).isEqualTo(3.0);
        assertThat(service.statsFor(PackageType.TEMPLATE, List.of("org.example.auth"))
                        .size())
                .isEqualTo(0);
    }

    private final class InMemoryReviews implements CommunityReviewRepository {

        @Override
        public void upsert(CommunityReview review) {
            reviews.put(review.packageType() + "|" + review.packageId() + "|" + review.author(), review);
        }

        @Override
        public Optional<CommunityReview> find(PackageType type, String packageId, String author) {
            return Optional.ofNullable(reviews.get(type + "|" + packageId + "|" + author));
        }

        @Override
        public Optional<CommunityReview> findById(String reviewId) {
            return reviews.values().stream()
                    .filter(review -> review.id().equals(reviewId))
                    .findFirst();
        }

        @Override
        public List<CommunityReview> listByPackage(PackageType type, String packageId) {
            return reviews.values().stream()
                    .filter(review ->
                            review.packageType() == type && review.packageId().equals(packageId))
                    .sorted(Comparator.comparing(CommunityReview::updatedAt).reversed())
                    .toList();
        }

        @Override
        public boolean deleteById(String reviewId) {
            return reviews.values().removeIf(review -> review.id().equals(reviewId));
        }

        @Override
        public Map<String, RatingStats> stats(PackageType type) {
            Map<String, List<Integer>> grouped = new HashMap<>();
            for (CommunityReview review : reviews.values()) {
                if (review.packageType() == type) {
                    grouped.computeIfAbsent(review.packageId(), id -> new ArrayList<>())
                            .add(review.rating());
                }
            }
            Map<String, RatingStats> result = new HashMap<>();
            grouped.forEach((id, ratings) -> result.put(
                    id,
                    new RatingStats(
                            ratings.size(),
                            ratings.stream()
                                    .mapToInt(Integer::intValue)
                                    .average()
                                    .orElse(0))));
            return Map.copyOf(result);
        }

        @Override
        public RatingStats statsFor(PackageType type, String packageId) {
            RatingStats stats = stats(type).get(packageId);
            return stats == null ? new RatingStats(0, null) : stats;
        }
    }
}

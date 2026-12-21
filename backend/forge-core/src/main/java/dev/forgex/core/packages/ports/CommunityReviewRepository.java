package dev.forgex.core.packages.ports;

import dev.forgex.core.packages.CommunityReview;
import dev.forgex.core.packages.PackageType;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Persistence port for community package reviews (V2.2, ADR-042). */
public interface CommunityReviewRepository {

    /** Inserts the review or replaces the author's existing review for the same package. */
    void upsert(CommunityReview review);

    Optional<CommunityReview> find(PackageType type, String packageId, String author);

    Optional<CommunityReview> findById(String reviewId);

    /** Published reviews of one package, newest update first. */
    List<CommunityReview> listByPackage(PackageType type, String packageId);

    /** Removes one review; returns whether a row was removed. */
    boolean deleteById(String reviewId);

    /** Average rating and review count per package id for one package type (all packages). */
    Map<String, RatingStats> stats(PackageType type);

    /** Average rating and review count of one package's published reviews. */
    RatingStats statsFor(PackageType type, String packageId);

    /** Aggregated rating statistics (review count and average rating, null when none). */
    record RatingStats(long count, Double average) {}
}

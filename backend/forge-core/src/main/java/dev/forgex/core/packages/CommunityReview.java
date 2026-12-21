package dev.forgex.core.packages;

import java.time.Instant;
import java.util.Objects;

/**
 * One community review (V2.2): a member's rating (1–5) with an optional comment for one installed
 * package. One review per account per package; reviews are organization-internal feedback and
 * carry no trust semantics (ADR-042).
 */
public record CommunityReview(
        String id,
        PackageType packageType,
        String packageId,
        String author,
        int rating,
        String comment,
        Instant createdAt,
        Instant updatedAt) {

    public CommunityReview {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(packageType, "packageType");
        Objects.requireNonNull(packageId, "packageId");
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        comment = comment == null ? "" : comment;
    }
}

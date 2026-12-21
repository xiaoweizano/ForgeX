package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.ports.CommunityReviewRepository;
import dev.forgex.core.packages.ports.CommunityReviewRepository.RatingStats;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Community package reviews (V2.2, ADR-042): members rate installed packages (1–5 with an
 * optional comment), one review per account per package. Administrators moderate by removing
 * reviews (the removal, including content, is captured in the audit log). Reviews are advisory
 * discovery feedback — they never change trust levels or bypass resolver/policy checks.
 */
public class CommunityReviewService {

    private static final Pattern PACKAGE_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+$");
    private static final int MAX_COMMENT = 1000;
    /** Cap for per-package listings; organizations are small and one review per member per package. */
    private static final int MAX_LIST = 200;

    private final CommunityReviewRepository repository;
    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public CommunityReviewService(
            CommunityReviewRepository repository,
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.repository = repository;
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** Creates or replaces the caller's review for one installed package; audited. */
    public CommunityReview upsert(
            PackageType type,
            String packageId,
            String author,
            Integer rating,
            String comment,
            String actor,
            String traceId) {
        String reviewer = requireActor(author);
        if (!PACKAGE_ID_PATTERN.matcher(packageId == null ? "" : packageId).matches()) {
            throw invalid("packageId must be a reverse-DNS package identifier.");
        }
        requireInstalled(type, packageId);
        if (rating == null || rating < 1 || rating > 5) {
            throw invalid("rating must be between 1 and 5.");
        }
        String text = comment == null ? "" : comment.strip();
        if (text.length() > MAX_COMMENT) {
            throw invalid("comment must be at most 1000 characters.");
        }
        Instant now = clock.instant();
        Instant created = repository
                .find(type, packageId, reviewer)
                .map(CommunityReview::createdAt)
                .orElse(now);
        CommunityReview review =
                new CommunityReview(idGenerator.generate(), type, packageId, reviewer, rating, text, created, now);
        repository.upsert(review);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "package.review.save",
                actorName(actor),
                "package." + type.apiName(),
                packageId,
                Json.toJson(Map.of("packageId", packageId, "author", reviewer, "rating", rating)),
                traceId,
                now));
        return review;
    }

    /** Removes the caller's own review; returns false when none exists. Audited. */
    public boolean deleteOwn(PackageType type, String packageId, String author, String actor, String traceId) {
        String reviewer = requireActor(author);
        if (!PACKAGE_ID_PATTERN.matcher(packageId == null ? "" : packageId).matches()) {
            return false;
        }
        CommunityReview review = repository.find(type, packageId, reviewer).orElse(null);
        if (review == null) {
            return false;
        }
        remove(review, "package.review.delete", actor, traceId);
        return true;
    }

    /** Removes any review (moderation, administrator only at the API layer); returns false when gone. Audited. */
    public boolean moderate(String reviewId, String actor, String traceId) {
        CommunityReview review = repository.findById(reviewId).orElse(null);
        if (review == null) {
            return false;
        }
        remove(review, "package.review.moderate", actor, traceId);
        return true;
    }

    /** Published reviews of one package, newest update first. */
    public List<CommunityReview> list(PackageType type, String packageId) {
        return repository.listByPackage(type, packageId).stream()
                .limit(MAX_LIST)
                .toList();
    }

    public RatingStats statsFor(PackageType type, String packageId) {
        return repository.statsFor(type, packageId);
    }

    /** Rating stats for the given package ids (used to enrich catalog summaries). */
    public Map<String, RatingStats> statsFor(PackageType type, List<String> packageIds) {
        Map<String, RatingStats> all = repository.stats(type);
        if (packageIds == null || packageIds.isEmpty()) {
            return Map.of();
        }
        return packageIds.stream()
                .filter(all::containsKey)
                .collect(java.util.stream.Collectors.toUnmodifiableMap(id -> id, all::get));
    }

    private void remove(CommunityReview review, String eventType, String actor, String traceId) {
        repository.deleteById(review.id());
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actorName(actor),
                "package." + review.packageType().apiName(),
                review.packageId(),
                Json.toJson(Map.of(
                        "packageId",
                        review.packageId(),
                        "author",
                        review.author(),
                        "rating",
                        review.rating(),
                        "moderator",
                        actorName(actor))),
                traceId,
                clock.instant()));
    }

    private static String requireActor(String author) {
        if (author == null || author.isBlank()) {
            throw new ForgeXException(ApiErrorCode.UNAUTHORIZED, "Sign in to review packages.");
        }
        return author.strip();
    }

    private static String actorName(String actor) {
        return actor == null || actor.isBlank() ? "local-operator" : actor;
    }

    private void requireInstalled(PackageType type, String packageId) {
        boolean installed = type == PackageType.PROVIDER
                ? !providerRepository.listVersions(packageId).isEmpty()
                : !templateRepository.listVersions(packageId).isEmpty();
        if (!installed) {
            throw new ForgeXException(
                    ApiErrorCode.NOT_FOUND,
                    "Unknown " + type.apiName() + " package '" + packageId + "' (no installed versions).");
        }
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }
}

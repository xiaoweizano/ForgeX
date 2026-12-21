package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.CommunityReviewService;
import dev.forgex.core.packages.PackageType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Community package reviews (V2.2, ADR-042): members rate installed packages and may delete their
 * own review; administrators moderate by removing any review (audited). One review per account
 * per package; ratings are advisory and never change trust levels.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Reviews")
public class CommunityReviewController {

    /** Request body for creating or replacing the caller's review. */
    public record ReviewRequest(Integer rating, String comment) {}

    private final CommunityReviewService reviewService;
    private final PackageDtoMapper mapper;

    public CommunityReviewController(CommunityReviewService reviewService, PackageDtoMapper mapper) {
        this.reviewService = reviewService;
        this.mapper = mapper;
    }

    @GetMapping("/providers/{providerId}/reviews")
    @Operation(summary = "List community reviews of a provider package")
    public ApiEnvelope<PackageDtos.ReviewPageDto> providerReviews(
            @PathVariable String providerId, HttpServletRequest request) {
        return reviews(PackageType.PROVIDER, providerId, request);
    }

    @PutMapping("/providers/{providerId}/reviews")
    @Operation(
            summary = "Create or replace your provider review",
            description = "rating must be 1–5; the optional comment is limited to 1000 characters."
                    + " The package must be installed. One review per account per package.")
    public ApiEnvelope<PackageDtos.CommunityReviewDto> saveProviderReview(
            @PathVariable String providerId,
            @RequestBody(required = false) ReviewRequest body,
            HttpServletRequest request) {
        return save(PackageType.PROVIDER, providerId, body, request);
    }

    @DeleteMapping("/providers/{providerId}/reviews")
    @Operation(summary = "Delete your own provider review")
    public ApiEnvelope<Void> deleteProviderReview(@PathVariable String providerId, HttpServletRequest request) {
        return deleteOwn(PackageType.PROVIDER, providerId, request);
    }

    @GetMapping("/templates/{templateId}/reviews")
    @Operation(summary = "List community reviews of a template package")
    public ApiEnvelope<PackageDtos.ReviewPageDto> templateReviews(
            @PathVariable String templateId, HttpServletRequest request) {
        return reviews(PackageType.TEMPLATE, templateId, request);
    }

    @PutMapping("/templates/{templateId}/reviews")
    @Operation(
            summary = "Create or replace your template review",
            description = "rating must be 1–5; the optional comment is limited to 1000 characters."
                    + " The package must be installed. One review per account per package.")
    public ApiEnvelope<PackageDtos.CommunityReviewDto> saveTemplateReview(
            @PathVariable String templateId,
            @RequestBody(required = false) ReviewRequest body,
            HttpServletRequest request) {
        return save(PackageType.TEMPLATE, templateId, body, request);
    }

    @DeleteMapping("/templates/{templateId}/reviews")
    @Operation(summary = "Delete your own template review")
    public ApiEnvelope<Void> deleteTemplateReview(@PathVariable String templateId, HttpServletRequest request) {
        return deleteOwn(PackageType.TEMPLATE, templateId, request);
    }

    @DeleteMapping("/packages/reviews/{reviewId}")
    @Operation(
            summary = "Remove a review (administrator moderation)",
            description = "Administrators may remove any review; the removal including its content is"
                    + " recorded in the audit log (package.review.moderate).")
    public ApiEnvelope<Void> moderate(@PathVariable String reviewId, HttpServletRequest request) {
        requireAdministrator(request);
        if (!reviewService.moderate(reviewId, actor(request), TraceContext.from(request))) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No review with that id.");
        }
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    private ApiEnvelope<PackageDtos.ReviewPageDto> reviews(
            PackageType type, String packageId, HttpServletRequest request) {
        var items =
                reviewService.list(type, packageId).stream().map(mapper::toDto).toList();
        var stats = reviewService.statsFor(type, packageId);
        Double average = stats.count() > 0 ? stats.average() : null;
        return ApiEnvelope.ok(
                new PackageDtos.ReviewPageDto(items, new PackageDtos.ReviewSummaryDto(stats.count(), average)),
                TraceContext.from(request));
    }

    private ApiEnvelope<PackageDtos.CommunityReviewDto> save(
            PackageType type, String packageId, ReviewRequest body, HttpServletRequest request) {
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A rating is required.");
        }
        return ApiEnvelope.ok(
                mapper.toDto(reviewService.upsert(
                        type,
                        packageId,
                        actor(request),
                        body.rating(),
                        body.comment(),
                        actor(request),
                        TraceContext.from(request))),
                TraceContext.from(request));
    }

    private ApiEnvelope<Void> deleteOwn(PackageType type, String packageId, HttpServletRequest request) {
        if (!reviewService.deleteOwn(type, packageId, actor(request), actor(request), TraceContext.from(request))) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "You have not reviewed this package.");
        }
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    private static void requireAdministrator(HttpServletRequest request) {
        // Local mode has no account identity; the operator is the administrator (ADR-014).
        Object username = request.getAttribute("forgex.auth.username");
        if (username != null && !"ADMIN".equals(request.getAttribute("forgex.auth.role"))) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }

    private static String actor(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.username");
        return value == null ? "local-operator" : value.toString();
    }
}

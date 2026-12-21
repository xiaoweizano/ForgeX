package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.PackageReviewService;
import dev.forgex.core.packages.PackageType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Package publication review (V2.0): administrators list the versions waiting for a decision and
 * approve (enable) or reject (tombstone) them. Members submit through the regular import endpoints;
 * versions arrive DISABLED + UNTRUSTED and enabling stays administrator-only.
 */
@RestController
@RequestMapping("/api/v1/packages/review")
@Tag(name = "Packages")
public class PackageReviewController {

    private final PackageReviewService reviewService;

    public PackageReviewController(PackageReviewService reviewService) {
        this.reviewService = reviewService;
    }

    public record ReviewRequest(String type, String id, String version) {}

    @GetMapping("/pending")
    @Operation(summary = "List package versions awaiting administrator review")
    public ApiEnvelope<java.util.List<PackageReviewService.PendingVersion>> pending(HttpServletRequest request) {
        return ApiEnvelope.ok(reviewService.pending(), TraceContext.from(request));
    }

    @PostMapping("/approve")
    @Operation(summary = "Approve a pending package version (enables it)")
    public ApiEnvelope<Object> approve(@RequestBody(required = false) ReviewRequest body, HttpServletRequest request) {
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        PackageType type = parseType(body.type());
        var record = reviewService.approve(type, body.id(), body.version(), actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(record, TraceContext.from(request));
    }

    @PostMapping("/reject")
    @Operation(summary = "Reject a pending package version (logical tombstone)")
    public ApiEnvelope<Object> reject(@RequestBody(required = false) ReviewRequest body, HttpServletRequest request) {
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        PackageType type = parseType(body.type());
        reviewService.reject(type, body.id(), body.version(), actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    private static PackageType parseType(String type) {
        if ("provider".equals(type)) {
            return PackageType.PROVIDER;
        }
        if ("template".equals(type)) {
            return PackageType.TEMPLATE;
        }
        throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "type must be 'provider' or 'template'.");
    }

    private static String actor(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.username");
        return value == null ? "local-operator" : value.toString();
    }
}

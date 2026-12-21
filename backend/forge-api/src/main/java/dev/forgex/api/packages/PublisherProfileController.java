package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.PublisherProfile;
import dev.forgex.core.packages.PublisherProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Publisher directory (V2.2): administrator-authored publisher profiles combined with signing key
 * status and package counts. Members read the directory; only administrators create, replace or
 * delete profiles (audited).
 */
@RestController
@RequestMapping("/api/v1/publishers")
@Tag(name = "Publishers")
public class PublisherProfileController {

    private final PublisherProfileService service;

    public PublisherProfileController(PublisherProfileService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List known publishers (profiles, registered keys and manifest publishers)")
    public ApiEnvelope<List<PublisherProfileService.DirectoryEntry>> list(HttpServletRequest request) {
        return ApiEnvelope.ok(service.directory(), TraceContext.from(request));
    }

    @GetMapping("/{publisherId}")
    @Operation(summary = "Get one publisher profile")
    public ApiEnvelope<PublisherProfile> get(@PathVariable String publisherId, HttpServletRequest request) {
        return ApiEnvelope.ok(
                service.find(publisherId)
                        .orElseThrow(() ->
                                new ForgeXException(ApiErrorCode.NOT_FOUND, "No publisher profile with that id.")),
                TraceContext.from(request));
    }

    @PutMapping("/{publisherId}")
    @Operation(
            summary = "Create or replace a publisher profile (administrator only)",
            description = "publisherId must be a reverse-DNS identifier matching the manifest signing publisherId;"
                    + " homepage must be an https URL (loopback http allowed) and contactEmail a valid address.")
    public ApiEnvelope<PublisherProfile> save(
            @PathVariable String publisherId,
            @RequestBody(required = false) PublisherProfile.Definition body,
            HttpServletRequest request) {
        requireAdministrator(request);
        return ApiEnvelope.ok(
                service.save(publisherId, body, actor(request), TraceContext.from(request)),
                TraceContext.from(request));
    }

    @DeleteMapping("/{publisherId}")
    @Operation(summary = "Remove a publisher profile (administrator only)")
    public ApiEnvelope<Void> delete(@PathVariable String publisherId, HttpServletRequest request) {
        requireAdministrator(request);
        if (!service.delete(publisherId, actor(request), TraceContext.from(request))) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No publisher profile with that id.");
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

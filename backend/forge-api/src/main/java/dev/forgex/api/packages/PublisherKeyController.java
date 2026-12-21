package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.PublisherKeyService;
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
 * Registered package publisher keys (V2.1): administrators register the Base64 X.509 public key of
 * a publisher; the import pipeline verifies manifest signatures against it. Members may read the
 * registry; writes are administrator-only and audited.
 */
@RestController
@RequestMapping("/api/v1/settings/publisher-keys")
@Tag(name = "Settings")
public class PublisherKeyController {

    private final PublisherKeyService service;

    public PublisherKeyController(PublisherKeyService service) {
        this.service = service;
    }

    public record RegisterRequest(String publicKey) {}

    @GetMapping
    @Operation(summary = "List registered publisher keys")
    public ApiEnvelope<List<PublisherKeyService.PublisherKey>> list(HttpServletRequest request) {
        return ApiEnvelope.ok(service.list(), TraceContext.from(request));
    }

    @PutMapping("/{publisherId}")
    @Operation(
            summary = "Register or replace a publisher public key (administrator only)",
            description = "publicKey must be the Base64 X.509 SubjectPublicKeyInfo (RSA, EC or Ed25519)."
                    + " Private keys never reach the platform.")
    public ApiEnvelope<PublisherKeyService.PublisherKey> register(
            @PathVariable String publisherId,
            @RequestBody(required = false) RegisterRequest body,
            HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        return ApiEnvelope.ok(
                service.register(publisherId, body.publicKey(), actor(request), TraceContext.from(request)),
                TraceContext.from(request));
    }

    @DeleteMapping("/{publisherId}")
    @Operation(summary = "Remove a registered publisher key (administrator only)")
    public ApiEnvelope<Void> delete(@PathVariable String publisherId, HttpServletRequest request) {
        requireAdministrator(request);
        if (!service.delete(publisherId, actor(request), TraceContext.from(request))) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No registered publisher key with that id.");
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

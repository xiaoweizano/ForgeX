package dev.forgex.api.security.oidc;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * OIDC single sign-on configuration (V2.1): administrators set the identity provider endpoints and
 * the account mapping; members read the safe status. The client secret is never stored here — it
 * comes from {@code forgex.security.oidc-client-secret} (environment variable).
 */
@RestController
@RequestMapping("/api/v1/settings/sso-oidc")
@Tag(name = "Settings")
public class OidcSettingsController {

    private final OidcService oidcService;
    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public OidcSettingsController(
            OidcService oidcService,
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.oidcService = oidcService;
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record OidcConfigDto(
            boolean enabled,
            String issuer,
            String clientId,
            String authorizationEndpoint,
            String tokenEndpoint,
            String jwksUri,
            String usernameClaim,
            String defaultRole,
            boolean autoProvision,
            String redirectUri,
            boolean clientSecretConfigured) {}

    @GetMapping
    @Operation(summary = "Read the OIDC single sign-on configuration")
    public ApiEnvelope<OidcConfigDto> get(HttpServletRequest request) {
        return ApiEnvelope.ok(toDto(oidcService.settings(), oidcService.status()), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the OIDC single sign-on configuration (administrator only)",
            description = "Endpoints must be plain http(s) URLs (http only for loopback). The client secret comes"
                    + " from forgex.security.oidc-client-secret and is never accepted or returned here.")
    public ApiEnvelope<OidcConfigDto> update(
            @RequestBody(required = false) OidcConfigDto body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        OidcSettings settings = OidcSettings.validate(new OidcSettings(
                body.enabled(),
                body.issuer(),
                body.clientId(),
                body.authorizationEndpoint(),
                body.tokenEndpoint(),
                body.jwksUri(),
                body.usernameClaim(),
                body.defaultRole(),
                body.autoProvision(),
                body.redirectUri()));
        oidcService.saveSettings(settings, actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(toDto(oidcService.settings(), oidcService.status()), TraceContext.from(request));
    }

    private static OidcConfigDto toDto(OidcSettings settings, OidcService.Status status) {
        return new OidcConfigDto(
                settings.enabled(),
                settings.issuer(),
                settings.clientId(),
                settings.authorizationEndpoint(),
                settings.tokenEndpoint(),
                settings.jwksUri(),
                settings.usernameClaim(),
                settings.defaultRole(),
                settings.autoProvision(),
                settings.redirectUri(),
                status.clientSecretConfigured());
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

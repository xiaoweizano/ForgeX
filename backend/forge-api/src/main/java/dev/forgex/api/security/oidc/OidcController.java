package dev.forgex.api.security.oidc;

import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.api.security.SessionStore;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * OIDC single sign-on endpoints (V2.1): a public status probe for the sign-in page, a start
 * redirect to the identity provider and the authorization-code callback that establishes the
 * regular ForgeX session cookie. All three are public paths (the session is what they produce);
 * the callback path is rate limited like password login.
 */
@RestController
@RequestMapping("/api/v1/auth/oidc")
@Tag(name = "Auth")
public class OidcController {

    public static final String START_PATH = "/api/v1/auth/oidc/start";
    public static final String CALLBACK_PATH = "/api/v1/auth/oidc/callback";
    public static final String STATUS_PATH = "/api/v1/auth/oidc/status";

    private final OidcService oidcService;
    private final SessionStore sessions;
    private final ForgeXSecurityProperties properties;

    public OidcController(OidcService oidcService, SessionStore sessions, ForgeXSecurityProperties properties) {
        this.oidcService = oidcService;
        this.sessions = sessions;
        this.properties = properties;
    }

    public record OidcStatusDto(boolean enabled, boolean clientSecretConfigured) {}

    @GetMapping("/status")
    @Operation(summary = "Whether OIDC single sign-on is enabled (public)")
    public ApiEnvelope<OidcStatusDto> status(HttpServletRequest request) {
        OidcService.Status status = oidcService.status();
        return ApiEnvelope.ok(
                new OidcStatusDto(status.enabled() && status.clientSecretConfigured(), status.clientSecretConfigured()),
                TraceContext.from(request));
    }

    @GetMapping("/start")
    @Operation(summary = "Start an OIDC login: redirects the browser to the identity provider")
    public void start(
            @RequestParam(required = false) String redirect, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        OidcSettings settings = oidcService.settings();
        if (!settings.enabled()) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "OIDC single sign-on is not enabled.");
        }
        String redirectUri = settings.redirectUri().isBlank()
                ? request.getRequestURL().toString().replace(START_PATH, CALLBACK_PATH)
                : settings.redirectUri();
        response.sendRedirect(oidcService.authorizationUrl(settings, redirect, redirectUri));
    }

    @GetMapping("/callback")
    @Operation(summary = "OIDC authorization-code callback: establishes the session cookie and redirects")
    public void callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpServletResponse response)
            throws IOException {
        OidcService.CallbackResult result = oidcService.complete(code, state, error);
        if (result.session() == null) {
            String message = URLEncoder.encode(
                    result.error() == null ? "Sign-in failed." : result.error(), StandardCharsets.UTF_8);
            response.sendRedirect("/login?oidcError=" + message);
            return;
        }
        ResponseCookie cookie = ResponseCookie.from(
                        SessionStore.COOKIE_NAME, result.session().id())
                .httpOnly(true)
                .sameSite("Strict")
                .path("/")
                .secure(properties.isSecureCookies())
                .maxAge(sessions.ttl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        response.sendRedirect(result.redirect());
    }
}

package dev.forgex.api.security;

import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Server-mode administrator authentication (ADR-017): session login for the UI and session
 * inspection. The session cookie is HttpOnly + SameSite=Strict; state-changing requests must echo
 * the session's CSRF token in {@code X-CSRF-Token}. API clients use the bearer token instead.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth")
public class AuthController {

    private final AuthService authService;
    private final SessionStore sessions;
    private final ForgeXSecurityProperties properties;

    public AuthController(AuthService authService, SessionStore sessions, ForgeXSecurityProperties properties) {
        this.authService = authService;
        this.sessions = sessions;
        this.properties = properties;
    }

    public record LoginRequest(String username, String password) {}

    public record LoginResponse(String username, String role, String csrfToken) {}

    public record SessionResponse(boolean authenticated, String username, String role, String csrfToken) {}

    @PostMapping("/login")
    @Operation(summary = "Log in as the administrator and start a UI session")
    public ApiEnvelope<LoginResponse> login(
            @RequestBody(required = false) LoginRequest body,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (body == null || body.username() == null || body.password() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "username and password are required.");
        }
        AuthService.LoginResult result =
                authService.login(body.username(), body.password(), TraceContext.from(request));
        ResponseCookie cookie = ResponseCookie.from(
                        SessionStore.COOKIE_NAME, result.session().id())
                .httpOnly(true)
                .sameSite("Strict")
                .path("/")
                .secure(properties.isSecureCookies())
                .maxAge(sessions.ttl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ApiEnvelope.ok(
                new LoginResponse(
                        result.username(),
                        result.session().role(),
                        result.session().csrfToken()),
                TraceContext.from(request));
    }

    @PostMapping("/logout")
    @Operation(summary = "End the current session")
    public ApiEnvelope<Object> logout(HttpServletRequest request, HttpServletResponse response) {
        String sessionId = AuthenticationFilter.sessionId(request);
        SessionStore.Session session = sessions.find(sessionId);
        authService.logout(sessionId, session == null ? null : session.username(), TraceContext.from(request));
        ResponseCookie cookie = ResponseCookie.from(SessionStore.COOKIE_NAME, "")
                .httpOnly(true)
                .sameSite("Strict")
                .path("/")
                .secure(properties.isSecureCookies())
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    @GetMapping("/session")
    @Operation(summary = "Describe the current session (requires authentication)")
    public ApiEnvelope<SessionResponse> session(HttpServletRequest request) {
        SessionStore.Session session = sessions.find(AuthenticationFilter.sessionId(request));
        if (session == null) {
            throw new ForgeXException(ApiErrorCode.UNAUTHORIZED, "No active session.");
        }
        return ApiEnvelope.ok(
                new SessionResponse(true, session.username(), session.role(), session.csrfToken()),
                TraceContext.from(request));
    }
}

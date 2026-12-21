package dev.forgex.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Server-mode authentication (ADR-017) once credentials are configured: a bearer API-token hash for
 * API clients, or the administrator session cookie for the UI. State-changing requests on a session
 * must carry the matching {@code X-CSRF-Token} (double-submit). Local mode and the explicit
 * unauthenticated escape hatch bypass this filter; a server without configured credentials keeps
 * failing closed in {@link dev.forgex.api.web.ServerModeGuardFilter}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class AuthenticationFilter extends OncePerRequestFilter {

    private static final String HEALTH_PATH = "/api/v1/system/health";
    private static final String LOGIN_PATH = "/api/v1/auth/login";
    /** OIDC single sign-on endpoints (V2.1): public by design — they produce the session. */
    private static final java.util.Set<String> OIDC_PUBLIC_PATHS =
            java.util.Set.of("/api/v1/auth/oidc/status", "/api/v1/auth/oidc/start", "/api/v1/auth/oidc/callback");

    private static final Set<String> STATE_CHANGING = Set.of("POST", "PUT", "DELETE", "PATCH");

    /** Request attribute holding the authenticated user's id. */
    public static final String ATTR_USER_ID = "forgex.auth.userId";
    /** Request attribute holding the authenticated username (or "api-token" for bearer clients). */
    public static final String ATTR_USERNAME = "forgex.auth.username";
    /** Request attribute holding the authenticated role (ADMIN or MEMBER). */
    public static final String ATTR_ROLE = "forgex.auth.role";

    private final PlatformMetadata metadata;
    private final ForgeXSecurityProperties properties;
    private final ServerAuthState authState;
    private final SessionStore sessions;
    private final ObjectMapper objectMapper;

    public AuthenticationFilter(
            PlatformMetadata metadata,
            ForgeXSecurityProperties properties,
            ServerAuthState authState,
            SessionStore sessions,
            ObjectMapper objectMapper) {
        this.metadata = metadata;
        this.properties = properties;
        this.authState = authState;
        this.sessions = sessions;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (metadata.runtimeMode() != RuntimeMode.SERVER
                || properties.isAllowUnauthenticatedServerMode()
                || !authState.isEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = pathWithinApplication(request);
        if (HEALTH_PATH.equals(path) || LOGIN_PATH.equals(path) || OIDC_PUBLIC_PATHS.contains(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (bearerAuthorized(request)) {
            // Static API tokens act as full administrators (backend integrations, ADR-026).
            request.setAttribute(ATTR_USER_ID, "api-token");
            request.setAttribute(ATTR_USERNAME, "api-token");
            request.setAttribute(ATTR_ROLE, "ADMIN");
            filterChain.doFilter(request, response);
            return;
        }
        SessionStore.Session session = sessions.find(sessionId(request));
        if (session == null) {
            reject(
                    request,
                    response,
                    ApiErrorCode.UNAUTHORIZED,
                    "Authentication is required: log in or present a valid API token.");
            return;
        }
        if (STATE_CHANGING.contains(request.getMethod().toUpperCase(java.util.Locale.ROOT))) {
            String presented = request.getHeader(SessionStore.CSRF_HEADER);
            if (presented == null
                    || !MessageDigest.isEqual(
                            presented.getBytes(StandardCharsets.UTF_8),
                            session.csrfToken().getBytes(StandardCharsets.UTF_8))) {
                reject(request, response, ApiErrorCode.FORBIDDEN, "A matching X-CSRF-Token header is required.");
                return;
            }
        }
        request.setAttribute(ATTR_USER_ID, session.userId());
        request.setAttribute(ATTR_USERNAME, session.username());
        request.setAttribute(ATTR_ROLE, session.role());
        filterChain.doFilter(request, response);
    }

    private boolean bearerAuthorized(HttpServletRequest request) {
        String hash = properties.getApiTokenHash();
        if (hash == null || hash.isBlank()) {
            return false;
        }
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return false;
        }
        return PasswordHashes.verify(header.substring("Bearer ".length()), hash);
    }

    static String sessionId(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (SessionStore.COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, ApiErrorCode code, String message)
            throws IOException {
        String traceId = TraceContext.from(request);
        ApiEnvelope<Object> envelope = ApiEnvelope.error(code, message, traceId);
        response.setStatus(code.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), envelope);
        response.flushBuffer();
    }

    private static String pathWithinApplication(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        return contextPath.isEmpty() ? uri : uri.substring(contextPath.length());
    }
}

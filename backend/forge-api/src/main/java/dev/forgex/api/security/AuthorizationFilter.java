package dev.forgex.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Server-mode role enforcement (ADR-026). Catalog administration, account management and settings
 * writes are administrator-only; members can read the catalog, generate, manage their own profiles
 * and view team history. Runs after {@link AuthenticationFilter}, which put the authenticated role
 * on the request.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 40)
public class AuthorizationFilter extends OncePerRequestFilter {

    private final PlatformMetadata metadata;
    private final ServerAuthState authState;
    private final ObjectMapper objectMapper;

    public AuthorizationFilter(PlatformMetadata metadata, ServerAuthState authState, ObjectMapper objectMapper) {
        this.metadata = metadata;
        this.authState = authState;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (metadata.runtimeMode() != RuntimeMode.SERVER || !authState.isEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = pathWithinApplication(request);
        if (!administratorOnly(request.getMethod(), path)) {
            filterChain.doFilter(request, response);
            return;
        }
        Object role = request.getAttribute(AuthenticationFilter.ATTR_ROLE);
        if ("ADMIN".equals(role)) {
            filterChain.doFilter(request, response);
            return;
        }
        String traceId = TraceContext.from(request);
        ApiEnvelope<Object> envelope =
                ApiEnvelope.error(ApiErrorCode.FORBIDDEN, "Administrator role required for this operation.", traceId);
        response.setStatus(ApiErrorCode.FORBIDDEN.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), envelope);
        response.flushBuffer();
    }

    /** Package submission endpoints members may call; imported versions wait disabled for review. */
    private static final java.util.Set<String> PACKAGE_SUBMISSION_PATHS = java.util.Set.of(
            "/api/v1/packages/providers/import", "/api/v1/packages/templates/import", "/api/v1/packages/git-import");

    /** Members read their private catalog (own submissions) without administrator rights. */
    private static final String PACKAGE_SUBMISSIONS_PATH = "/api/v1/packages/submissions";

    private static final String PACKAGE_SUBMISSION_WITHDRAW_PATH = "/api/v1/packages/submissions/withdraw";

    /**
     * The V2.0 administrator surface: package registry review/lifecycle changes, accounts and
     * settings writes. Members may submit packages for review (V2.0 publishing workflow) — the
     * submission arrives disabled and untrusted, and enabling is the administrator's decision.
     */
    static boolean administratorOnly(String method, String path) {
        String normalizedMethod = method == null ? "GET" : method.toUpperCase(Locale.ROOT);
        if (path.startsWith("/api/v1/packages/")) {
            if ("GET".equals(normalizedMethod) && PACKAGE_SUBMISSIONS_PATH.equals(path)) {
                return false;
            }
            if ("POST".equals(normalizedMethod) && PACKAGE_SUBMISSION_WITHDRAW_PATH.equals(path)) {
                return false;
            }
            if ("POST".equals(normalizedMethod) && path.equals("/api/v1/packages/offline-catalog/import")) {
                return false;
            }
            return !("POST".equals(normalizedMethod) && PACKAGE_SUBMISSION_PATHS.contains(path));
        }
        if (path.startsWith("/api/v1/users")) {
            return true;
        }
        if (path.equals("/api/v1/stacks") || path.startsWith("/api/v1/stacks/")) {
            // Members browse golden paths; creating, replacing and deleting stay administrator-only.
            return !"GET".equals(normalizedMethod);
        }
        if (path.equals("/api/v1/publishers") || path.startsWith("/api/v1/publishers/")) {
            // Members browse the publisher directory; profiles are curated by administrators.
            return !"GET".equals(normalizedMethod);
        }
        // Settings writes are administrator-only, including sub-resources such as the
        // catalog-override, package-policy, package-signing, publisher-keys and audit-retention
        // documents. The audit retention purge is an administrator action too.
        if (path.startsWith("/api/v1/settings/")) {
            return !"GET".equals(normalizedMethod);
        }
        return "PUT".equals(normalizedMethod) && path.equals("/api/v1/settings");
    }

    private static String pathWithinApplication(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        return contextPath.isEmpty() ? uri : uri.substring(contextPath.length());
    }
}

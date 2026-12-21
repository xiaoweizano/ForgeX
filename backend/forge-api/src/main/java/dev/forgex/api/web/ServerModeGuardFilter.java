package dev.forgex.api.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Fails closed in server mode until authentication is implemented.
 *
 * <p>Liveness health remains public. Every API, OpenAPI document and Swagger UI request is rejected
 * with a structured {@code SERVER_MODE_NOT_READY} response unless the operator explicitly enables
 * the local-experiment flag.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class ServerModeGuardFilter extends OncePerRequestFilter {

    static final String HEALTH_PATH = "/api/v1/system/health";

    private final PlatformMetadata metadata;
    private final ForgeXSecurityProperties securityProperties;
    private final dev.forgex.api.security.ServerAuthState authState;
    private final ObjectMapper objectMapper;

    public ServerModeGuardFilter(
            PlatformMetadata metadata,
            ForgeXSecurityProperties securityProperties,
            dev.forgex.api.security.ServerAuthState authState,
            ObjectMapper objectMapper) {
        this.metadata = metadata;
        this.securityProperties = securityProperties;
        this.authState = authState;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!mustGuard(request)) {
            filterChain.doFilter(request, response);
            return;
        }
        String traceId = TraceContext.from(request);
        ApiEnvelope<Object> envelope = ApiEnvelope.error(ApiErrorCode.SERVER_MODE_NOT_READY, null, traceId);
        response.setStatus(ApiErrorCode.SERVER_MODE_NOT_READY.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), envelope);
        response.flushBuffer();
    }

    private boolean mustGuard(HttpServletRequest request) {
        if (metadata.runtimeMode() != RuntimeMode.SERVER || securityProperties.isAllowUnauthenticatedServerMode()) {
            return false;
        }
        // Once authentication is active (configured credentials or database accounts), the
        // AuthenticationFilter owns the server-mode gate.
        if (authState.isEnabled()) {
            return false;
        }
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String path = pathWithinApplication(request);
        if (HEALTH_PATH.equals(path) || path.startsWith("/api/v1/auth/oidc/")) {
            return false;
        }
        return path.startsWith("/api/") || path.startsWith("/v3/api-docs") || path.startsWith("/swagger-ui");
    }

    private static String pathWithinApplication(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        return contextPath.isEmpty() ? uri : uri.substring(contextPath.length());
    }
}

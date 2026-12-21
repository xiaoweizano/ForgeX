package dev.forgex.api.ratelimit;

import dev.forgex.api.web.TraceContext;
import dev.forgex.core.ratelimit.SlidingWindowRateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Burst protection for the expensive write endpoints: package imports and generation requests.
 * Over-limit requests receive the standard 429 envelope. Rate limiting counts every accepted
 * request (including those that later fail validation) so runaway clients cannot bypass the cap
 * by sending malformed bodies.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final SlidingWindowRateLimiter importLimiter;
    private final SlidingWindowRateLimiter generationLimiter;
    private final SlidingWindowRateLimiter loginLimiter;

    public RateLimitFilter(int importsPerHour, int generationsPerHour, int loginAttemptsPerMinute) {
        this.importLimiter = new SlidingWindowRateLimiter(importsPerHour, 3_600_000);
        this.generationLimiter = new SlidingWindowRateLimiter(generationsPerHour, 3_600_000);
        this.loginLimiter = new SlidingWindowRateLimiter(loginAttemptsPerMinute, 60_000);
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        String key = clientKey(request);
        if (path.equals("/api/v1/auth/login") || path.equals("/api/v1/auth/oidc/callback")) {
            // Brute-force protection for the single administrator account (ADR-017) and the OIDC
            // authorization-code callback (V2.1).
            if (!loginLimiter.tryAcquire(key, Instant.now())) {
                reject(request, response);
                return;
            }
        } else if (path.equals("/api/v1/packages/providers/import")
                || path.equals("/api/v1/packages/templates/import")) {
            if (!importLimiter.tryAcquire(key, Instant.now())) {
                reject(request, response);
                return;
            }
        } else if (path.equals("/api/v1/generations")) {
            if (!generationLimiter.tryAcquire(key, Instant.now())) {
                reject(request, response);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(429);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write("{\"code\":\"RATE_LIMITED\","
                        + "\"message\":\"Too many requests; slow down and retry later.\","
                        + "\"data\":null,\"traceId\":\"" + TraceContext.from(request) + "\"}");
    }

    private String clientKey(HttpServletRequest request) {
        // V1 is single-instance: the remote address is a stable client identity without auth.
        String forwarded = request.getHeader("X-Forwarded-For");
        return forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].strip() : request.getRemoteAddr();
    }
}

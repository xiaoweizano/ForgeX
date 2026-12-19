package dev.forgex.api.security;

import dev.forgex.api.config.ForgeXSecurityProperties;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory administrator sessions (ADR-017): the server runs a single administrator, so sessions
 * live in this process and expire after the configured TTL (server restarts invalidate them). Each
 * session carries its own CSRF token for the double-submit check on state-changing requests.
 */
@Component
public class SessionStore {

    public static final String COOKIE_NAME = "FORGEX_SESSION";
    public static final String CSRF_HEADER = "X-CSRF-Token";

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Clock clock;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    public SessionStore(Clock clock, ForgeXSecurityProperties properties) {
        this.clock = clock;
        this.ttl = Duration.ofHours(Math.max(1, properties.getSessionTtlHours()));
    }

    public Session create(String userId, String username, String role) {
        pruneExpired();
        Session session = new Session(
                randomToken(),
                randomToken(),
                userId,
                username,
                role,
                clock.instant().plus(ttl));
        sessions.put(session.id(), session);
        return session;
    }

    /** The live session for an id, or null when absent/expired. */
    public Session find(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        Session session = sessions.get(id);
        if (session == null) {
            return null;
        }
        if (session.expiresAt().isBefore(clock.instant())) {
            sessions.remove(id);
            return null;
        }
        return session;
    }

    public void invalidate(String id) {
        if (id != null) {
            sessions.remove(id);
        }
    }

    /** Ends every session of one user (account disabled, password reset, role change). */
    public void invalidateByUser(String userId) {
        if (userId != null) {
            sessions.entrySet().removeIf(entry -> userId.equals(entry.getValue().userId()));
        }
    }

    public Duration ttl() {
        return ttl;
    }

    private void pruneExpired() {
        Instant now = clock.instant();
        sessions.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** One user session: opaque id, CSRF token, identity snapshot and expiry. */
    public record Session(
            String id, String csrfToken, String userId, String username, String role, Instant expiresAt) {}
}

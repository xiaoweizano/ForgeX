package dev.forgex.api.security;

import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.security.PasswordHashes;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Server-mode administrator authentication (ADR-017): password login, logout and auditing. */
@Service
public class AuthService {

    private final ForgeXSecurityProperties properties;
    private final SessionStore sessions;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public AuthService(
            ForgeXSecurityProperties properties,
            SessionStore sessions,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.properties = properties;
        this.sessions = sessions;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public LoginResult login(String username, String password, String traceId) {
        if (properties.getAdminPasswordHash() == null
                || properties.getAdminPasswordHash().isBlank()) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Password login is not configured on this server.");
        }
        boolean usernameMatches = username != null
                && MessageDigest.isEqual(
                        username.getBytes(StandardCharsets.UTF_8),
                        properties.getAdminUsername().getBytes(StandardCharsets.UTF_8));
        if (!usernameMatches || !PasswordHashes.verify(password, properties.getAdminPasswordHash())) {
            audit("auth.login.failed", properties.getAdminUsername(), traceId, "login failed");
            throw new ForgeXException(ApiErrorCode.UNAUTHORIZED, "Invalid username or password.");
        }
        SessionStore.Session session = sessions.create();
        audit("auth.login", properties.getAdminUsername(), traceId, "login");
        return new LoginResult(session, properties.getAdminUsername());
    }

    public void logout(String sessionId, String traceId) {
        sessions.invalidate(sessionId);
        audit("auth.logout", properties.getAdminUsername(), traceId, "logout");
    }

    private void audit(String eventType, String actor, String traceId, String outcome) {
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor,
                "security",
                actor,
                Json.toJson(Map.of("outcome", outcome)),
                traceId,
                clock.instant()));
    }

    /** Issued session plus the administrator name; the CSRF token is delivered by cookie handling. */
    public record LoginResult(SessionStore.Session session, String username) {}
}

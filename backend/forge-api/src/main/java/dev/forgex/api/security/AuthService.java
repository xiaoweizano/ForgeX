package dev.forgex.api.security;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.security.PasswordHashes;
import dev.forgex.core.users.AppUser;
import dev.forgex.core.users.UserStatus;
import dev.forgex.core.users.ports.UserRepository;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Server-mode authentication against the account database (ADR-017, ADR-026): password login, the
 * disabled-account check and audited logins. Sessions snapshot the user's identity and role; role
 * or status changes end the user's sessions in the management flows.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final SessionStore sessions;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public AuthService(
            UserRepository userRepository,
            SessionStore sessions,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.userRepository = userRepository;
        this.sessions = sessions;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public LoginResult login(String username, String password, String traceId) {
        Optional<AppUser> candidate =
                username == null ? Optional.empty() : userRepository.findByUsername(username.strip());
        if (candidate.isEmpty()
                || !PasswordHashes.verify(password, candidate.get().passwordHash())) {
            audit("auth.login.failed", username == null ? "unknown" : username, traceId, "invalid credentials");
            throw new ForgeXException(ApiErrorCode.UNAUTHORIZED, "Invalid username or password.");
        }
        AppUser user = candidate.get();
        if (user.status() != UserStatus.ACTIVE) {
            audit("auth.login.failed", user.username(), traceId, "account disabled");
            throw new ForgeXException(ApiErrorCode.UNAUTHORIZED, "This account is disabled.");
        }
        SessionStore.Session session =
                sessions.create(user.id(), user.username(), user.role().name());
        audit("auth.login", user.username(), traceId, "login");
        return new LoginResult(session, user.username());
    }

    public void logout(String sessionId, String username, String traceId) {
        sessions.invalidate(sessionId);
        audit("auth.logout", username == null ? "unknown" : username, traceId, "logout");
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

    /** Issued session plus the account name. */
    public record LoginResult(SessionStore.Session session, String username) {}
}

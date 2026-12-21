package dev.forgex.core.users;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.security.PasswordHashes;
import dev.forgex.core.users.ports.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Account management use cases (ADR-026): creation with password policy, updates that always keep
 * at least one active administrator, password resets, and first-start bootstrap of the
 * administrator from the legacy single-admin configuration.
 */
public class UserService {

    public static final String DEFAULT_ORG = "default";
    private static final Pattern USERNAME = Pattern.compile("^[a-z][a-z0-9._-]{2,63}$");
    private static final int MIN_PASSWORD_LENGTH = 10;

    private final UserRepository repository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public UserService(UserRepository repository, IdGenerator idGenerator, Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public AppUser create(String username, String password, String displayName, UserRole role) {
        String normalized = normalizeUsername(username);
        requirePassword(password);
        if (role == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A role is required (ADMIN or MEMBER).");
        }
        if (repository.findByUsername(normalized).isPresent()) {
            throw new ForgeXException(ApiErrorCode.CONFLICT, "The username '" + normalized + "' is already taken.");
        }
        Instant now = clock.instant();
        AppUser user = new AppUser(
                idGenerator.generate(),
                DEFAULT_ORG,
                normalized,
                PasswordHashes.hash(password),
                displayName,
                role,
                UserStatus.ACTIVE,
                now,
                now);
        repository.insert(user);
        return user;
    }

    public AppUser update(String id, String displayName, UserRole role, UserStatus status) {
        AppUser existing = require(id);
        UserRole nextRole = role == null ? existing.role() : role;
        UserStatus nextStatus = status == null ? existing.status() : status;
        boolean losesAdmin = existing.role() == UserRole.ADMIN
                && existing.status() == UserStatus.ACTIVE
                && (nextRole != UserRole.ADMIN || nextStatus != UserStatus.ACTIVE);
        if (losesAdmin && activeAdminCount() <= 1) {
            throw new ForgeXException(
                    ApiErrorCode.CONFLICT,
                    "At least one active administrator must remain; promote another user first.");
        }
        AppUser updated = new AppUser(
                existing.id(),
                existing.orgId(),
                existing.username(),
                existing.passwordHash(),
                displayName == null ? existing.displayName() : displayName,
                nextRole,
                nextStatus,
                existing.createdAt(),
                clock.instant());
        repository.update(updated);
        return updated;
    }

    public AppUser resetPassword(String id, String password) {
        AppUser existing = require(id);
        requirePassword(password);
        AppUser updated = new AppUser(
                existing.id(),
                existing.orgId(),
                existing.username(),
                PasswordHashes.hash(password),
                existing.displayName(),
                existing.role(),
                existing.status(),
                existing.createdAt(),
                clock.instant());
        repository.update(updated);
        return updated;
    }

    public AppUser findById(String id) {
        return require(id);
    }

    /**
     * Provisions an account for an externally authenticated identity (OIDC SSO, V2.1). External
     * accounts carry a random, never-shared password hash so they cannot log in with a password
     * unless an administrator resets one.
     */
    public AppUser provisionExternal(String username, String displayName, UserRole role) {
        String normalized = normalizeUsername(username);
        if (role == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A role is required (ADMIN or MEMBER).");
        }
        if (repository.findByUsername(normalized).isPresent()) {
            throw new ForgeXException(ApiErrorCode.CONFLICT, "The username '" + normalized + "' is already taken.");
        }
        Instant now = clock.instant();
        AppUser user = new AppUser(
                idGenerator.generate(),
                DEFAULT_ORG,
                normalized,
                PasswordHashes.hash(idGenerator.generate() + idGenerator.generate()),
                displayName,
                role,
                UserStatus.ACTIVE,
                now,
                now);
        repository.insert(user);
        return user;
    }

    public List<AppUser> list() {
        return repository.list();
    }

    /**
     * First-start bootstrap: when no account exists and the legacy single-administrator hash is
     * configured, create the ADMIN from it. Safe to call repeatedly.
     */
    public boolean ensureBootstrapAdmin(String username, String passwordHash) {
        if (repository.count() > 0 || passwordHash == null || passwordHash.isBlank()) {
            return false;
        }
        String normalized;
        try {
            normalized = normalizeUsername(username);
        } catch (ForgeXException e) {
            normalized = "admin";
        }
        Instant now = clock.instant();
        repository.insert(new AppUser(
                idGenerator.generate(),
                DEFAULT_ORG,
                normalized,
                passwordHash,
                null,
                UserRole.ADMIN,
                UserStatus.ACTIVE,
                now,
                now));
        return true;
    }

    private long activeAdminCount() {
        return repository.list().stream()
                .filter(user -> user.role() == UserRole.ADMIN && user.status() == UserStatus.ACTIVE)
                .count();
    }

    private AppUser require(String id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "User not found."));
    }

    private static String normalizeUsername(String username) {
        if (username == null || !USERNAME.matcher(username.strip()).matches()) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED,
                    "Usernames are 3-64 characters: lowercase letters, digits, '.', '_' or '-', starting"
                            + " with a letter.");
        }
        return username.strip();
    }

    private static void requirePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED,
                    "Passwords must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
    }
}

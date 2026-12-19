package dev.forgex.api.security;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.users.AppUser;
import dev.forgex.core.users.UserRole;
import dev.forgex.core.users.UserService;
import dev.forgex.core.users.UserStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Account administration (ADR-026). Administrator-only: the authenticated role is taken from the
 * request attribute set by {@link AuthenticationFilter}; role or status changes and password
 * resets end the affected user's sessions immediately.
 */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
public class UserController {

    private final UserService userService;
    private final SessionStore sessions;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public UserController(
            UserService userService,
            SessionStore sessions,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.userService = userService;
        this.sessions = sessions;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record UserDto(
            String id,
            String username,
            String displayName,
            String role,
            String status,
            String createdAt,
            String updatedAt) {}

    public record CreateUserRequest(String username, String password, String displayName, String role) {}

    public record UpdateUserRequest(String displayName, String role, String status) {}

    public record ResetPasswordRequest(String password) {}

    @GetMapping
    @Operation(summary = "List platform accounts (administrator only)")
    public ApiEnvelope<List<UserDto>> list(HttpServletRequest request) {
        requireAdmin(request);
        return ApiEnvelope.ok(
                userService.list().stream().map(UserController::toDto).toList(), TraceContext.from(request));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account (administrator only)")
    public ApiEnvelope<UserDto> create(@RequestBody CreateUserRequest body, HttpServletRequest request) {
        requireAdmin(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        AppUser user = userService.create(body.username(), body.password(), body.displayName(), parseRole(body.role()));
        audit(request, "user.create", user.username());
        return ApiEnvelope.ok(toDto(user), TraceContext.from(request));
    }

    @PutMapping("/{userId}")
    @Operation(summary = "Update an account's profile, role or status (administrator only)")
    public ApiEnvelope<UserDto> update(
            @PathVariable String userId, @RequestBody UpdateUserRequest body, HttpServletRequest request) {
        requireAdmin(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        AppUser before = userService.findById(userId);
        AppUser updated = userService.update(
                userId, body.displayName(), parseOptionalRole(body.role()), parseOptionalStatus(body.status()));
        boolean identityChanged = before.role() != updated.role() || before.status() != updated.status();
        if (identityChanged) {
            sessions.invalidateByUser(updated.id());
        }
        audit(request, "user.update", updated.username());
        return ApiEnvelope.ok(toDto(updated), TraceContext.from(request));
    }

    @PostMapping("/{userId}/password")
    @Operation(summary = "Reset an account's password (administrator only)")
    public ApiEnvelope<UserDto> resetPassword(
            @PathVariable String userId, @RequestBody ResetPasswordRequest body, HttpServletRequest request) {
        requireAdmin(request);
        if (body == null || body.password() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A new password is required.");
        }
        AppUser updated = userService.resetPassword(userId, body.password());
        sessions.invalidateByUser(updated.id());
        audit(request, "user.password-reset", updated.username());
        return ApiEnvelope.ok(toDto(updated), TraceContext.from(request));
    }

    private static void requireAdmin(HttpServletRequest request) {
        Object role = request.getAttribute(AuthenticationFilter.ATTR_ROLE);
        if (!"ADMIN".equals(role)) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }

    private void audit(HttpServletRequest request, String eventType, String subjectUsername) {
        Object actor = request.getAttribute(AuthenticationFilter.ATTR_USERNAME);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor == null ? "system" : actor.toString(),
                "user",
                subjectUsername,
                Json.toJson(Map.of("user", subjectUsername)),
                TraceContext.from(request),
                clock.instant()));
    }

    private static UserRole parseRole(String role) {
        if (role == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A role is required (ADMIN or MEMBER).");
        }
        try {
            return UserRole.valueOf(role);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Role must be ADMIN or MEMBER.");
        }
    }

    private static UserRole parseOptionalRole(String role) {
        return role == null || role.isBlank() ? null : parseRole(role);
    }

    private static UserStatus parseOptionalStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return UserStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Status must be ACTIVE or DISABLED.");
        }
    }

    private static UserDto toDto(AppUser user) {
        return new UserDto(
                user.id(),
                user.username(),
                user.displayName(),
                user.role().name(),
                user.status().name(),
                user.createdAt().toString(),
                user.updatedAt().toString());
    }
}

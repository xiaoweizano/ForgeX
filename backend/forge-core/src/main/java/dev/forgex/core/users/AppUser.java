package dev.forgex.core.users;

import java.time.Instant;
import java.util.Objects;

/** A platform account belonging to the single organization (ADR-026). */
public record AppUser(
        String id,
        String orgId,
        String username,
        String passwordHash,
        String displayName,
        UserRole role,
        UserStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public AppUser {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(orgId, "orgId");
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(passwordHash, "passwordHash");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (displayName != null && displayName.isBlank()) {
            displayName = null;
        }
    }
}

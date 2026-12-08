package dev.forgex.core.platform;

import java.util.List;
import java.util.Objects;

/** Non-secret settings that may be returned by the settings API. */
public record SettingsSnapshot(
        int artifactRetentionDays,
        long maxPackageArchiveBytes,
        int maxPackageEntries,
        int buildVerificationTimeoutSeconds,
        List<String> corsAllowedOrigins) {

    public SettingsSnapshot {
        if (artifactRetentionDays < 1) {
            throw new IllegalArgumentException("artifactRetentionDays must be positive");
        }
        if (maxPackageArchiveBytes < 1 || maxPackageEntries < 1) {
            throw new IllegalArgumentException("package limits must be positive");
        }
        if (buildVerificationTimeoutSeconds < 1) {
            throw new IllegalArgumentException("buildVerificationTimeoutSeconds must be positive");
        }
        corsAllowedOrigins = List.copyOf(Objects.requireNonNull(corsAllowedOrigins));
    }
}

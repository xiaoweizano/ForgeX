package dev.forgex.api.system;

import java.util.List;

/** Safe platform settings view. Secrets are never included. */
public record PlatformSettingsResponse(
        String runtimeMode,
        int artifactRetentionDays,
        long maxPackageArchiveBytes,
        int maxPackageEntries,
        boolean buildVerificationEnabled,
        int buildVerificationTimeoutSeconds,
        List<String> corsAllowedOrigins) {

    public PlatformSettingsResponse {
        corsAllowedOrigins = List.copyOf(corsAllowedOrigins);
    }
}

package dev.forgex.core.build;

import java.util.List;

/** Resource and environment policy for build verification (ADR-016). */
public record BuildVerificationPolicy(
        boolean enabled,
        boolean serverMode,
        String isolation,
        List<String> command,
        int timeoutSeconds,
        int maxLogBytes,
        boolean offline,
        String mavenSettingsFile) {

    public BuildVerificationPolicy {
        command = List.copyOf(command == null ? List.of() : command);
        if (timeoutSeconds < 30 || timeoutSeconds > 3600) {
            throw new IllegalArgumentException("timeoutSeconds must be between 30 and 3600");
        }
        if (maxLogBytes < 1024 || maxLogBytes > 16 * 1024 * 1024) {
            throw new IllegalArgumentException("maxLogBytes must be between 1 KiB and 16 MiB");
        }
        if (enabled && command.isEmpty()) {
            throw new IllegalArgumentException("A build command is required when verification is enabled");
        }
    }

    /** Server mode requires a sandbox worker; until then verification is rejected. */
    public boolean permitted() {
        return enabled && !serverMode;
    }
}

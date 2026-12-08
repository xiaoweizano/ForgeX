package dev.forgex.core.build;

import java.util.List;
import java.util.Objects;

/** Outcome of running a build verification. */
public record BuildVerificationOutcome(
        BuildVerificationStatus status, int exitCode, long durationMs, String log, List<String> command) {

    public BuildVerificationOutcome {
        Objects.requireNonNull(status, "status");
        log = log == null ? "" : log;
        command = List.copyOf(command == null ? List.of() : command);
    }

    public String commandProfile() {
        return String.join(" ", command);
    }
}

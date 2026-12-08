package dev.forgex.core.packages;

import java.util.Objects;

/** Input for the package import use case. Content is untrusted until validated. */
public record ImportCommand(
        PackageType type,
        byte[] content,
        String originalFilename,
        PackageSourceType sourceType,
        String sourceUri,
        String sourceRevision,
        String actor,
        String traceId,
        boolean builtin) {

    public ImportCommand {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(sourceType, "sourceType");
        if (actor == null || actor.isBlank()) {
            actor = "system";
        }
        if (traceId != null && traceId.isBlank()) {
            traceId = null;
        }
    }
}

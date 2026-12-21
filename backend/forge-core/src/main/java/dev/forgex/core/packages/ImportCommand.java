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
        boolean builtin,
        PackageVisibility visibility) {

    public ImportCommand {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(sourceType, "sourceType");
        if (actor == null || actor.isBlank()) {
            actor = "system";
        }
        if (traceId != null && traceId.isBlank()) {
            traceId = null;
        }
        if (visibility == null) {
            visibility = PackageVisibility.SHARED;
        }
    }

    /** Imports into the shared organization catalog (local mode, administrators, built-ins). */
    public ImportCommand(
            PackageType type,
            byte[] content,
            String originalFilename,
            PackageSourceType sourceType,
            String sourceUri,
            String sourceRevision,
            String actor,
            String traceId,
            boolean builtin) {
        this(
                type,
                content,
                originalFilename,
                sourceType,
                sourceUri,
                sourceRevision,
                actor,
                traceId,
                builtin,
                PackageVisibility.SHARED);
    }
}

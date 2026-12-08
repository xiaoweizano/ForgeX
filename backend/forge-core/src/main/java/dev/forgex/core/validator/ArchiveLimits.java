package dev.forgex.core.validator;

/** Resource limits enforced while inspecting an uploaded package archive (ADR-013, SECURITY.md). */
public record ArchiveLimits(
        long maxArchiveBytes,
        int maxEntries,
        long maxFileBytes,
        long maxTotalUncompressedBytes,
        int maxCompressionRatio) {

    public ArchiveLimits {
        if (maxArchiveBytes < 1 || maxEntries < 1 || maxFileBytes < 1 || maxTotalUncompressedBytes < 1) {
            throw new IllegalArgumentException("Archive limits must be positive");
        }
        if (maxCompressionRatio < 1) {
            throw new IllegalArgumentException("maxCompressionRatio must be at least 1");
        }
    }
}

package dev.forgex.core.validator;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Result of inspecting one package archive.
 *
 * <p>{@code contents} keeps the decompressed file bytes in memory (bounded by {@link ArchiveLimits})
 * so the manifest and referenced JSON Schemas can be validated without extracting to disk. The
 * archive itself is never extracted with operating-system link semantics; entries are treated as
 * plain file content only.
 */
public record ArchiveInspection(
        PackageValidationReport report,
        int entryCount,
        List<PackageFileEntry> files,
        Map<String, byte[]> contents,
        byte[] manifestBytes,
        long totalUncompressedBytes) {

    public ArchiveInspection {
        files = List.copyOf(files);
        contents = Map.copyOf(contents);
        manifestBytes = manifestBytes == null ? null : manifestBytes.clone();
    }

    public Set<String> filePaths() {
        return contents.keySet();
    }

    public static ArchiveInspection empty(PackageValidationReport report) {
        return new ArchiveInspection(report, 0, List.of(), Map.of(), null, 0);
    }
}

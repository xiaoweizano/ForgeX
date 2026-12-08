package dev.forgex.core.validator;

import dev.forgex.common.hash.Sha256;
import dev.forgex.core.packages.PackageType;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Inspects a package archive without extracting it to disk.
 *
 * <p>Enforces the archive safety rules from {@code schemas/README.md} and {@code docs/SECURITY.md}:
 * archive size, entry count, per-file size, total uncompressed size, whole-archive compression
 * ratio, path character set, {@code .}/{@code ..} segments, absolute/backslash/duplicate paths and
 * CRC integrity. Symlink entries cannot be materialized because the platform never extracts with OS
 * semantics; every entry is handled as plain bytes.
 */
public final class ArchiveInspector {

    private static final int MAX_PATH_LENGTH = 512;
    private static final int DRAIN_BUFFER = 8_192;

    public ArchiveInspection inspect(PackageType type, byte[] archive, ArchiveLimits limits) {
        var report = PackageValidationReport.empty();
        if (archive.length > limits.maxArchiveBytes()) {
            return ArchiveInspection.empty(report.with(ValidationDiagnostic.error(
                    "ARCHIVE_TOO_LARGE",
                    null,
                    "Archive exceeds the configured limit of " + limits.maxArchiveBytes() + " bytes.",
                    "Reduce the archive size or ask the operator to raise the limit.")));
        }

        var files = new ArrayList<PackageFileEntry>();
        var contents = new LinkedHashMap<String, byte[]>();
        var seenPaths = new HashSet<String>();
        long totalUncompressed = 0;
        int entryCount = 0;
        boolean tooManyEntries = false;
        boolean corrupt = false;

        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > limits.maxEntries()) {
                    tooManyEntries = true;
                    break;
                }
                String path = entry.getName();
                String pathProblem = pathProblem(path, entry.isDirectory());
                if (pathProblem != null) {
                    report = report.with(ValidationDiagnostic.error("UNSAFE_ENTRY_PATH", path, pathProblem));
                    continue;
                }
                if (!seenPaths.add(entry.isDirectory() ? path : path)) {
                    report = report.with(ValidationDiagnostic.error(
                            "DUPLICATE_ENTRY_PATH",
                            path,
                            "The archive contains duplicate entries for this path.",
                            "Rebuild the archive so every path appears exactly once."));
                    continue;
                }
                if (entry.isDirectory()) {
                    continue;
                }

                ReadResult read = readBounded(zip, limits.maxFileBytes());
                if (read.oversized()) {
                    report = report.with(ValidationDiagnostic.error(
                            "FILE_TOO_LARGE",
                            path,
                            "File exceeds the per-file limit of " + limits.maxFileBytes() + " bytes.",
                            "Split oversized assets or ask the operator to raise the limit."));
                    continue;
                }
                totalUncompressed += read.size();
                if (totalUncompressed > limits.maxTotalUncompressedBytes()) {
                    report = report.with(ValidationDiagnostic.error(
                            "TOTAL_UNCOMPRESSED_TOO_LARGE",
                            path,
                            "Total uncompressed size exceeds " + limits.maxTotalUncompressedBytes() + " bytes.",
                            "Remove unnecessary assets from the package."));
                    continue;
                }
                byte[] content = read.content();
                contents.put(path, content);
                files.add(new PackageFileEntry(path, Sha256.hex(content), read.size()));
            }
        } catch (ZipException e) {
            corrupt = true;
        } catch (IOException e) {
            corrupt = true;
        }

        if (corrupt) {
            report = report.with(ValidationDiagnostic.error(
                    "ARCHIVE_CORRUPT",
                    null,
                    "The archive could not be read; it may be truncated or corrupt.",
                    "Re-export the package archive and try again."));
            return new ArchiveInspection(report, entryCount, files, contents, null, totalUncompressed);
        }
        if (tooManyEntries) {
            report = report.with(ValidationDiagnostic.error(
                    "TOO_MANY_ENTRIES",
                    null,
                    "Archive contains more than " + limits.maxEntries() + " entries.",
                    "Reduce the number of files in the package."));
        }
        if (archive.length > 0 && totalUncompressed > (long) archive.length * limits.maxCompressionRatio()) {
            report = report.with(ValidationDiagnostic.error(
                    "ARCHIVE_BOMB",
                    null,
                    "Compression ratio exceeds the configured maximum of " + limits.maxCompressionRatio() + ":1.",
                    "Package archives must not be compressed bomb payloads."));
        }

        byte[] manifestBytes = contents.get(type.manifestFilename());
        if (manifestBytes == null) {
            report = report.with(ValidationDiagnostic.error(
                    "MANIFEST_MISSING",
                    "/" + type.manifestFilename(),
                    "The archive must contain " + type.manifestFilename() + " at its root.",
                    "Add the manifest file at the archive root."));
        }
        String alternate = type.manifestFilename().replace(".yaml", ".yml");
        if (contents.containsKey(alternate)) {
            report = report.with(ValidationDiagnostic.warning(
                    "DUPLICATE_MANIFEST_CANDIDATE",
                    "/" + alternate,
                    "Archive contains " + alternate + "; only " + type.manifestFilename() + " is read.",
                    "Remove the redundant manifest file to avoid confusion."));
        }

        return new ArchiveInspection(report, entryCount, files, contents, manifestBytes, totalUncompressed);
    }

    private String pathProblem(String path, boolean directory) {
        if (path == null || path.isEmpty()) {
            return "Archive entry names must not be empty.";
        }
        if (path.length() > MAX_PATH_LENGTH) {
            return "Archive entry name exceeds " + MAX_PATH_LENGTH + " characters.";
        }
        if (path.indexOf('\\') >= 0) {
            return "Archive entry names must use forward slashes.";
        }
        if (path.startsWith("/")) {
            return "Archive entry names must be relative.";
        }
        String withoutTrailingSlash = directory ? path.substring(0, path.length() - 1) : path;
        if (withoutTrailingSlash.isEmpty()) {
            return "Archive entry names must not be empty.";
        }
        if (withoutTrailingSlash.contains("//")) {
            return "Archive entry names must not contain empty segments.";
        }
        for (String segment : withoutTrailingSlash.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..")) {
                return "Archive entry names must not contain '.' or '..' segments.";
            }
            if (!segment.matches("[A-Za-z0-9._-]{1,255}")) {
                return "Archive entry names may only use ASCII letters, digits, '.', '_' and '-'.";
            }
        }
        return null;
    }

    private ReadResult readBounded(ZipInputStream zip, long maxFileBytes) throws IOException {
        var buffer = new ByteArrayOutputStream();
        byte[] scratch = new byte[DRAIN_BUFFER];
        long total = 0;
        boolean oversized = false;
        int read;
        while ((read = zip.read(scratch)) != -1) {
            total += read;
            if (total > maxFileBytes) {
                oversized = true;
                buffer.reset();
                continue;
            }
            buffer.write(scratch, 0, read);
        }
        return new ReadResult(buffer.toByteArray(), total, oversized);
    }

    private record ReadResult(byte[] content, long size, boolean oversized) {}
}

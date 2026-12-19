package dev.forgex.core.generation;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The transport-free V1.3 write core shared by the platform's local-mode API and the local agent:
 * preflights and writes a generated archive into a user-selected directory with the same safety
 * rules everywhere — the target must be an existing absolute directory (the filesystem root is
 * rejected), every entry is path-checked to stay inside it, conflicts need explicit per-file
 * decisions, and every overwrite is backed up under
 * {@code .forgex-backup/<jobOrRequestId>-<timestamp>/} first, so it is reversible.
 */
public class ArchiveWriter {

    public static final String DECISION_OVERWRITE = "overwrite";
    public static final String DECISION_SKIP = "skip";

    private static final String BACKUP_DIR = ".forgex-backup";
    private static final DateTimeFormatter BACKUP_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss").withZone(ZoneOffset.UTC);
    private static final int MAX_ENTRIES = 20_000;

    private final Clock clock;

    public ArchiveWriter(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Preflight: compares the archive contents against the target directory, writing nothing. */
    public WritePreview preview(byte[] zip, String directory) {
        Path root = validatedDirectory(directory);
        Map<String, byte[]> files = archiveFiles(zip);
        List<WritePreview.PreviewEntry> entries = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : files.entrySet()) {
            Path existing = resolveEntry(root, entry.getKey());
            if (!Files.exists(existing)) {
                entries.add(new WritePreview.PreviewEntry(entry.getKey(), "NEW", 0));
                continue;
            }
            byte[] current;
            try {
                current = Files.readAllBytes(existing);
            } catch (IOException e) {
                throw new ForgeXException(
                        ApiErrorCode.BAD_REQUEST, "A target file could not be read: " + entry.getKey(), e);
            }
            if (Arrays.equals(current, entry.getValue())) {
                entries.add(new WritePreview.PreviewEntry(entry.getKey(), "UNCHANGED", current.length));
            } else {
                entries.add(new WritePreview.PreviewEntry(entry.getKey(), "CONFLICT", current.length));
            }
        }
        return new WritePreview(root.toString(), entries);
    }

    /**
     * Executes the write. Conflicts need an explicit overwrite/skip decision; overwrites back up.
     * {@code requestId} names the backup directory so several writes stay distinguishable.
     */
    public WriteOutcome write(byte[] zip, String directory, Map<String, String> decisions, String requestId) {
        Path root = validatedDirectory(directory);
        Map<String, String> resolvedDecisions = decisions == null ? Map.of() : decisions;
        Map<String, byte[]> files = archiveFiles(zip);

        // Validate every decision target before touching the disk: unknown paths and invalid values
        // fail the whole write, and every conflict must be decided explicitly.
        for (Map.Entry<String, String> decision : resolvedDecisions.entrySet()) {
            if (!files.containsKey(decision.getKey())) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED, "Decision for unknown file '" + decision.getKey() + "'.");
            }
            if (!DECISION_OVERWRITE.equals(decision.getValue()) && !DECISION_SKIP.equals(decision.getValue())) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Decision for '" + decision.getKey() + "' must be 'overwrite' or 'skip'.");
            }
        }
        WritePreview preview = preview(zip, root.toString());
        for (WritePreview.PreviewEntry entry : preview.files()) {
            if ("CONFLICT".equals(entry.state()) && !resolvedDecisions.containsKey(entry.path())) {
                throw new ForgeXException(
                        ApiErrorCode.CONFLICT,
                        "File '" + entry.path() + "' exists with different content; choose overwrite or skip.");
            }
        }

        Instant now = clock.instant();
        String backupName =
                (requestId == null || requestId.isBlank() ? "write" : requestId) + "-" + BACKUP_STAMP.format(now);
        Path backupRoot = root.resolve(BACKUP_DIR).resolve(backupName);
        List<String> written = new ArrayList<>();
        List<String> unchanged = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<String> backedUp = new ArrayList<>();
        try {
            for (Map.Entry<String, byte[]> entry : files.entrySet()) {
                Path target = resolveEntry(root, entry.getKey());
                boolean exists = Files.exists(target);
                if (exists && Arrays.equals(Files.readAllBytes(target), entry.getValue())) {
                    unchanged.add(entry.getKey());
                    continue;
                }
                if (exists) {
                    if (DECISION_SKIP.equals(resolvedDecisions.get(entry.getKey()))) {
                        skipped.add(entry.getKey());
                        continue;
                    }
                    Path backup = resolveEntry(backupRoot, entry.getKey());
                    Files.createDirectories(backup.getParent());
                    Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
                    backedUp.add(entry.getKey());
                }
                Files.createDirectories(target.getParent());
                Files.write(target, entry.getValue());
                written.add(entry.getKey());
            }
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Writing the project failed: " + e.getMessage(), e);
        }
        return new WriteOutcome(root.toString(), written, unchanged, skipped, backedUp);
    }

    /** The target must be an existing absolute directory; the filesystem root is rejected. */
    public static Path validatedDirectory(String directory) {
        if (directory == null || directory.isBlank()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A target directory is required.");
        }
        Path path;
        try {
            path = Path.of(directory.strip());
        } catch (java.nio.file.InvalidPathException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "The target directory is not a valid path.");
        }
        if (!path.isAbsolute()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "The target directory must be an absolute path.");
        }
        Path root = path.normalize();
        if (root.getParent() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "The filesystem root cannot be a target.");
        }
        if (!Files.isDirectory(root)) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED,
                    "The target directory must already exist (create it first, then write).");
        }
        return root;
    }

    /** Resolves one archive-relative path under the root and rejects anything escaping it. */
    private static Path resolveEntry(Path root, String relative) {
        String normalized = relative.replace('\\', '/');
        if (normalized.startsWith("/")
                || normalized.contains("..")
                || normalized.contains("//")
                || normalized.isBlank()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Unsafe artifact entry path: " + relative);
        }
        Path target = root.resolve(normalized).normalize();
        if (!target.startsWith(root)) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Artifact entry escapes the target: " + relative);
        }
        return target;
    }

    /** Reads the archive into a sorted relative-path → content map. */
    private static Map<String, byte[]> archiveFiles(byte[] zip) {
        Map<String, byte[]> files = new TreeMap<>();
        int entries = 0;
        try (ZipInputStream stream = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                if (++entries > MAX_ENTRIES) {
                    throw new ForgeXException(
                            ApiErrorCode.VALIDATION_FAILED, "The artifact contains too many entries.");
                }
                files.put(entry.getName(), stream.readAllBytes());
            }
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "The artifact ZIP could not be read.", e);
        }
        return files;
    }

    /** Preflight result; {@code state} is NEW, UNCHANGED or CONFLICT per file. */
    public record WritePreview(String directory, List<WritePreview.PreviewEntry> files) {

        public WritePreview {
            Objects.requireNonNull(directory, "directory");
            files = List.copyOf(files);
        }

        public record PreviewEntry(String path, String state, long existingBytes) {}
    }

    /** Executed write result. */
    public record WriteOutcome(
            String directory,
            List<String> written,
            List<String> unchanged,
            List<String> skipped,
            List<String> backedUp) {

        public WriteOutcome {
            Objects.requireNonNull(directory, "directory");
            written = List.copyOf(written);
            unchanged = List.copyOf(unchanged);
            skipped = List.copyOf(skipped);
            backedUp = List.copyOf(backedUp);
        }
    }
}

package dev.forgex.core.generation;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.common.id.Ulids;
import dev.forgex.core.generation.ports.PlanSnapshotRepository;
import dev.forgex.core.generator.Generator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Local-mode platform use case for V3.2 drift analysis: compares a project directory with a
 * generation job's immutable report. Strictly read-only — it hashes files and never writes,
 * deletes or executes anything.
 */
public class DriftService {

    /**
     * Directories that hold build output, VCS metadata, caches or platform backups rather than
     * project source. Matches inside them are ignored unless the path is part of the job's report.
     */
    static final Set<String> IGNORED_DIRECTORIES = Set.of(
            ".forgex-backup",
            ".git",
            ".gradle",
            ".idea",
            ".vscode",
            ".venv",
            "venv",
            "node_modules",
            "target",
            "build",
            "out",
            "__pycache__");

    private static final int MAX_LOCAL_FILES = 20_000;

    private final GenerationJobService jobService;
    private final PlanSnapshotRepository snapshotRepository;

    public DriftService(GenerationJobService jobService, PlanSnapshotRepository snapshotRepository) {
        this.jobService = Objects.requireNonNull(jobService, "jobService");
        this.snapshotRepository = Objects.requireNonNull(snapshotRepository, "snapshotRepository");
    }

    public ProjectDrift analyze(String jobId, String directory) {
        if (!Ulids.isValid(jobId)) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Generation id must be a 26-character ULID.");
        }
        jobService
                .findById(jobId)
                .orElseThrow(() -> new ForgeXException(ApiErrorCode.NOT_FOUND, "Generation job not found."));
        Path root = ArchiveWriter.validatedDirectory(directory);
        JsonNode report = jobService.report(jobId);
        String planHash = snapshotRepository
                .findByJobId(jobId)
                .map(PlanSnapshotRecord::planSha256)
                .orElse(null);
        Set<String> expectedPaths = new HashSet<>();
        report.path("files").forEach(file -> expectedPaths.add(file.path("path").asText()));
        return ProjectDrift.compute(jobId, planHash, root.toString(), report, localChecksums(root, expectedPaths));
    }

    /**
     * Walks the directory and hashes every regular file that could count as project content.
     * Symbolic links are never followed, platform metadata and build/VCS/cache directories are
     * skipped unless the report lists that exact path, and the file count is capped.
     */
    private static Map<String, String> localChecksums(Path root, Set<String> expectedPaths) {
        Map<String, String> checksums = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .sorted()
                    .toList()) {
                String relative = root.relativize(file).toString().replace('\\', '/');
                if (isIgnored(relative, expectedPaths.contains(relative))) {
                    continue;
                }
                if (checksums.size() >= MAX_LOCAL_FILES) {
                    throw new ForgeXException(
                            ApiErrorCode.VALIDATION_FAILED,
                            "The target directory has too many files to analyze (limit " + MAX_LOCAL_FILES + ").");
                }
                checksums.put(relative, Sha256.hex(Files.readAllBytes(file)));
            }
        } catch (IOException | UncheckedIOException e) {
            throw new ForgeXException(
                    ApiErrorCode.BAD_REQUEST, "The target directory could not be analyzed: " + e.getMessage(), e);
        }
        return checksums;
    }

    private static boolean isIgnored(String relative, boolean expected) {
        if (relative.equals(Generator.REPORT_PATH)) {
            return true;
        }
        String[] segments = relative.split("/");
        for (int i = 0; i < segments.length - 1; i++) {
            if (IGNORED_DIRECTORIES.contains(segments[i])) {
                return !expected;
            }
        }
        return false;
    }
}

package dev.forgex.core.generation;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * Read-only drift between a live project directory and a generation job's report (V3.2, ADR-046).
 * The observational companion of the upgrade assistant: it only compares checksums and never
 * writes or executes anything.
 *
 * <p>Per path: {@link #STATE_MODIFIED} (present in the report and locally with a different
 * checksum), {@link #STATE_DELETED} (in the report, missing locally) or {@link #STATE_ADDED}
 * (locally present, unknown to the report). Identical files only count towards
 * {@link Summary#unchanged()}.
 */
public record ProjectDrift(
        String jobId, String planHash, String directory, boolean inSync, Summary summary, List<Entry> files) {

    public static final String STATE_MODIFIED = "MODIFIED";
    public static final String STATE_DELETED = "DELETED";
    public static final String STATE_ADDED = "ADDED";

    public ProjectDrift {
        Objects.requireNonNull(jobId, "jobId");
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(summary, "summary");
        files = List.copyOf(files);
    }

    /**
     * Computes the drift. {@code report} is the job's generation report JSON (its {@code files}
     * array carries the expected checksums); {@code localChecksums} maps every considered local
     * relative path to its SHA-256.
     */
    public static ProjectDrift compute(
            String jobId, String planHash, String directory, JsonNode report, Map<String, String> localChecksums) {
        Map<String, String> expected = new LinkedHashMap<>();
        report.path("files")
                .forEach(file -> expected.put(
                        file.path("path").asText(), file.path("sha256").asText()));

        TreeSet<String> paths = new TreeSet<>(expected.keySet());
        paths.addAll(localChecksums.keySet());
        List<Entry> entries = new ArrayList<>();
        int unchanged = 0;
        for (String path : paths) {
            String expectedSha = expected.get(path);
            String localSha = localChecksums.get(path);
            if (expectedSha != null && localSha != null) {
                if (expectedSha.equals(localSha)) {
                    unchanged++;
                } else {
                    entries.add(new Entry(path, STATE_MODIFIED, expectedSha, localSha));
                }
            } else if (expectedSha != null) {
                entries.add(new Entry(path, STATE_DELETED, expectedSha, null));
            } else {
                entries.add(new Entry(path, STATE_ADDED, null, localSha));
            }
        }
        int modified = 0;
        int deleted = 0;
        int added = 0;
        for (Entry entry : entries) {
            switch (entry.state()) {
                case STATE_MODIFIED -> modified++;
                case STATE_DELETED -> deleted++;
                case STATE_ADDED -> added++;
                default -> {}
            }
        }
        Summary summary = new Summary(unchanged, modified, deleted, added);
        return new ProjectDrift(jobId, planHash, directory, entries.isEmpty(), summary, entries);
    }

    public record Entry(String path, String state, String expectedSha256, String localSha256) {}

    public record Summary(int unchanged, int modified, int deleted, int added) {}
}

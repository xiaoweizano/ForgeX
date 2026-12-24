package dev.forgex.core.generation;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.hash.Sha256;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * File-level comparison between an existing generation job and a newly resolved plan (V3.2,
 * ADR-046): every file the new plan would add or change is classified against the directory's
 * actual state and the checksums recorded in the old generation's report, so the upgrade assistant
 * can distinguish safe replacements from local user work that must never be overwritten silently.
 *
 * <p>States:
 * <ul>
 *   <li>{@link #STATE_NEW} — absent from the target directory; safe to write.</li>
 *   <li>{@link #STATE_UNCHANGED_SINCE_GENERATION} — the local file still matches the old
 *       generation report checksum; safe to replace.</li>
 *   <li>{@link #STATE_USER_MODIFIED} — the local content differs from the old report (or the file
 *       is unknown to the old generation); requires an explicit per-file decision.</li>
 *   <li>{@link #STATE_UP_TO_DATE} — the local file already has the new content.</li>
 *   <li>{@link #STATE_REMOVED_FROM_PLAN} — produced by the old generation but no longer in the new
 *       plan; reported for awareness and never deleted.</li>
 * </ul>
 * Files whose content the new plan does not change are omitted entirely.
 */
public record UpgradeDiff(List<Entry> entries, Summary summary) {

    public static final String STATE_NEW = "NEW";
    public static final String STATE_UNCHANGED_SINCE_GENERATION = "UNCHANGED_SINCE_GENERATION";
    public static final String STATE_USER_MODIFIED = "USER_MODIFIED";
    public static final String STATE_UP_TO_DATE = "UP_TO_DATE";
    public static final String STATE_REMOVED_FROM_PLAN = "REMOVED_FROM_PLAN";

    public static final String DECISION_REPLACE = "replace";
    public static final String DECISION_KEEP = "keep";
    public static final String DECISION_MERGE_LATER = "merge-later";

    public static final List<String> DECISIONS = List.of(DECISION_REPLACE, DECISION_KEEP, DECISION_MERGE_LATER);

    public UpgradeDiff {
        entries = List.copyOf(entries);
        Objects.requireNonNull(summary, "summary");
    }

    /** Reads one directory file's bytes; returns {@code null} when the file does not exist. */
    @FunctionalInterface
    public interface LocalFileSource {
        byte[] read(String relativePath);
    }

    public static UpgradeDiff empty() {
        return new UpgradeDiff(List.of(), new Summary(0, 0, 0, 0, 0));
    }

    /**
     * Computes the diff. {@code oldReport} is the generation report JSON of the job being upgraded
     * (its {@code files} array carries the original checksums); {@code newFiles} is the rendered
     * file map of the new plan.
     */
    public static UpgradeDiff compute(JsonNode oldReport, Map<String, byte[]> newFiles, LocalFileSource local) {
        Map<String, String> oldChecksums = new LinkedHashMap<>();
        oldReport
                .path("files")
                .forEach(file -> oldChecksums.put(
                        file.path("path").asText(), file.path("sha256").asText()));

        List<Entry> entries = new ArrayList<>();
        for (String path : new TreeSet<>(newFiles.keySet())) {
            String newSha = Sha256.hex(newFiles.get(path));
            String oldSha = oldChecksums.get(path);
            if (newSha.equals(oldSha)) {
                continue; // the new plan does not change this file
            }
            byte[] localBytes = local.read(path);
            String localSha = localBytes == null ? null : Sha256.hex(localBytes);
            String state;
            if (localBytes == null) {
                state = STATE_NEW;
            } else if (newSha.equals(localSha)) {
                state = STATE_UP_TO_DATE;
            } else if (oldSha != null && oldSha.equals(localSha)) {
                state = STATE_UNCHANGED_SINCE_GENERATION;
            } else {
                state = STATE_USER_MODIFIED;
            }
            entries.add(new Entry(path, state, oldSha, newSha, localSha, STATE_USER_MODIFIED.equals(state), null));
        }
        for (Map.Entry<String, String> old : oldChecksums.entrySet()) {
            String path = old.getKey();
            if (newFiles.containsKey(path)) {
                continue;
            }
            byte[] localBytes = local.read(path);
            String localSha = localBytes == null ? null : Sha256.hex(localBytes);
            entries.add(new Entry(path, STATE_REMOVED_FROM_PLAN, old.getValue(), null, localSha, false, null));
        }
        entries.sort(Comparator.comparing(Entry::path));
        return new UpgradeDiff(entries, summarize(entries));
    }

    /** Attaches the applied decisions (executed results); previews keep {@code decision} null. */
    public UpgradeDiff withDecisions(Map<String, String> decisions) {
        Map<String, String> resolved = decisions == null ? Map.of() : decisions;
        List<Entry> applied = entries.stream()
                .map(entry -> entry.requiresDecision() ? entry.withDecision(resolved.get(entry.path())) : entry)
                .toList();
        return new UpgradeDiff(applied, summary);
    }

    private static Summary summarize(List<Entry> entries) {
        int newFiles = 0;
        int unchangedSinceGeneration = 0;
        int userModified = 0;
        int upToDate = 0;
        int removedFromPlan = 0;
        for (Entry entry : entries) {
            switch (entry.state()) {
                case STATE_NEW -> newFiles++;
                case STATE_UNCHANGED_SINCE_GENERATION -> unchangedSinceGeneration++;
                case STATE_USER_MODIFIED -> userModified++;
                case STATE_UP_TO_DATE -> upToDate++;
                case STATE_REMOVED_FROM_PLAN -> removedFromPlan++;
                default -> {}
            }
        }
        return new Summary(newFiles, unchangedSinceGeneration, userModified, upToDate, removedFromPlan);
    }

    public record Entry(
            String path,
            String state,
            String oldSha256,
            String newSha256,
            String localSha256,
            boolean requiresDecision,
            String decision) {

        public Entry withDecision(String value) {
            return new Entry(path, state, oldSha256, newSha256, localSha256, requiresDecision, value);
        }
    }

    public record Summary(
            int newFiles, int unchangedSinceGeneration, int userModified, int upToDate, int removedFromPlan) {}
}

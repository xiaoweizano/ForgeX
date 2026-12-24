package dev.forgex.core.generation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.hash.Sha256;
import dev.forgex.core.packages.Json;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** File-level upgrade classification rules (V3.2, ADR-046). */
class UpgradeDiffTest {

    private static final String OLD_REPORT =
            """
        {
          "files": [
            {"path": "README.md", "sha256": "%s"},
            {"path": "application.yml", "sha256": "%s"},
            {"path": "pom.xml", "sha256": "%s"},
            {"path": "src/A.java", "sha256": "%s"},
            {"path": "src/Removed.java", "sha256": "%s"}
          ]
        }
        """.formatted(sha("old readme"), sha("old app"), sha("old pom"), sha("old a"), sha("old removed"));

    @Test
    void classifiesEveryChangedFileAgainstReportChecksumsAndDirectoryState() {
        Map<String, byte[]> newFiles = new LinkedHashMap<>();
        newFiles.put("README.md", bytes("old readme")); // unchanged by the new plan → omitted
        newFiles.put("application.yml", bytes("new app"));
        newFiles.put("pom.xml", bytes("new pom"));
        newFiles.put("src/A.java", bytes("new a"));
        newFiles.put("src/NewFile.txt", bytes("brand new"));
        newFiles.put("src/UserAdded.java", bytes("from plan"));

        Map<String, byte[]> local = new LinkedHashMap<>();
        local.put("README.md", bytes("old readme"));
        local.put("application.yml", bytes("edited app"));
        local.put("pom.xml", bytes("old pom"));
        local.put("src/A.java", bytes("new a"));
        local.put("src/UserAdded.java", bytes("mine"));
        local.put("src/Removed.java", bytes("old removed"));

        UpgradeDiff diff = UpgradeDiff.compute(parse(OLD_REPORT), newFiles, local::get);

        assertThat(diff.entries())
                .extracting(UpgradeDiff.Entry::path, UpgradeDiff.Entry::state, UpgradeDiff.Entry::requiresDecision)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("application.yml", UpgradeDiff.STATE_USER_MODIFIED, true),
                        org.assertj.core.groups.Tuple.tuple(
                                "pom.xml", UpgradeDiff.STATE_UNCHANGED_SINCE_GENERATION, false),
                        org.assertj.core.groups.Tuple.tuple("src/A.java", UpgradeDiff.STATE_UP_TO_DATE, false),
                        org.assertj.core.groups.Tuple.tuple("src/NewFile.txt", UpgradeDiff.STATE_NEW, false),
                        org.assertj.core.groups.Tuple.tuple(
                                "src/Removed.java", UpgradeDiff.STATE_REMOVED_FROM_PLAN, false),
                        org.assertj.core.groups.Tuple.tuple(
                                "src/UserAdded.java", UpgradeDiff.STATE_USER_MODIFIED, true));
        assertThat(diff.summary()).isEqualTo(new UpgradeDiff.Summary(1, 1, 2, 1, 1));

        UpgradeDiff.Entry pom = entry(diff, "pom.xml");
        assertThat(pom.oldSha256()).isEqualTo(sha("old pom"));
        assertThat(pom.newSha256()).isEqualTo(sha("new pom"));
        assertThat(pom.localSha256()).isEqualTo(sha("old pom"));

        UpgradeDiff.Entry removed = entry(diff, "src/Removed.java");
        assertThat(removed.oldSha256()).isEqualTo(sha("old removed"));
        assertThat(removed.newSha256()).isNull();
        assertThat(removed.localSha256()).isEqualTo(sha("old removed"));

        assertThat(diff.entries()).noneMatch(entry -> entry.path().equals("README.md"));
    }

    @Test
    void newPlanFileExistingLocallyWithDifferentContentIsUserModified() {
        Map<String, byte[]> newFiles = Map.of("fresh.txt", bytes("plan content"));
        UpgradeDiff diff = UpgradeDiff.compute(parse("{\"files\": []}"), newFiles, path -> bytes("local content"));
        assertThat(entry(diff, "fresh.txt").state()).isEqualTo(UpgradeDiff.STATE_USER_MODIFIED);
        assertThat(entry(diff, "fresh.txt").oldSha256()).isNull();
    }

    @Test
    void missingLocalFilesAreNew() {
        Map<String, byte[]> newFiles = Map.of("fresh.txt", bytes("plan content"));
        UpgradeDiff diff = UpgradeDiff.compute(parse("{\"files\": []}"), newFiles, path -> null);
        assertThat(entry(diff, "fresh.txt").state()).isEqualTo(UpgradeDiff.STATE_NEW);
        assertThat(entry(diff, "fresh.txt").localSha256()).isNull();
        assertThat(diff.summary()).isEqualTo(new UpgradeDiff.Summary(1, 0, 0, 0, 0));
    }

    @Test
    void emptyDiffReportsZeroSummary() {
        UpgradeDiff diff = UpgradeDiff.compute(parse("{\"files\": []}"), Map.of(), path -> null);
        assertThat(diff.entries()).isEmpty();
        assertThat(diff.summary()).isEqualTo(new UpgradeDiff.Summary(0, 0, 0, 0, 0));
        assertThat(UpgradeDiff.empty()).isEqualTo(diff);
    }

    @Test
    void decisionsAttachOnlyToEntriesThatRequireThem() {
        Map<String, byte[]> newFiles = Map.of(
                "a.txt", bytes("new a"),
                "b.txt", bytes("new b"),
                "c.txt", bytes("new c"));
        Map<String, String> decisions = Map.of(
                "a.txt", UpgradeDiff.DECISION_REPLACE,
                "b.txt", UpgradeDiff.DECISION_MERGE_LATER);
        UpgradeDiff diff = UpgradeDiff.compute(
                        parse("{\"files\": [{\"path\": \"c.txt\", \"sha256\": \"" + sha("old c") + "\"}]}"),
                        newFiles,
                        path -> path.equals("a.txt") || path.equals("b.txt") ? bytes("mine") : bytes("old c"))
                .withDecisions(decisions);
        assertThat(entry(diff, "a.txt").decision()).isEqualTo(UpgradeDiff.DECISION_REPLACE);
        assertThat(entry(diff, "b.txt").decision()).isEqualTo(UpgradeDiff.DECISION_MERGE_LATER);
        assertThat(entry(diff, "c.txt").decision()).isNull();
    }

    private static UpgradeDiff.Entry entry(UpgradeDiff diff, String path) {
        return diff.entries().stream()
                .filter(entry -> entry.path().equals(path))
                .findFirst()
                .orElseThrow();
    }

    private static JsonNode parse(String json) {
        return Json.parseJson(json);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String sha(String value) {
        return Sha256.hex(bytes(value));
    }
}

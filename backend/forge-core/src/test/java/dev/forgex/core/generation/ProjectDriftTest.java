package dev.forgex.core.generation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.hash.Sha256;
import dev.forgex.core.packages.Json;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Read-only drift classification rules (V3.2, ADR-046). */
class ProjectDriftTest {

    private static final String REPORT = """
        {
          "files": [
            {"path": "README.md", "sha256": "%s"},
            {"path": "pom.xml", "sha256": "%s"},
            {"path": "src/A.java", "sha256": "%s"}
          ]
        }
        """.formatted(sha("old readme"), sha("old pom"), sha("old a"));

    @Test
    void reportsModifiedDeletedAndAddedFilesAndCountsUnchanged() {
        Map<String, String> local = Map.of(
                "pom.xml", sha("old pom"),
                "src/A.java", sha("edited a"),
                "notes.txt", sha("user notes"));

        ProjectDrift drift = ProjectDrift.compute("job-1", "plan-hash", "/projects/demo", parse(REPORT), local);

        assertThat(drift.jobId()).isEqualTo("job-1");
        assertThat(drift.planHash()).isEqualTo("plan-hash");
        assertThat(drift.directory()).isEqualTo("/projects/demo");
        assertThat(drift.inSync()).isFalse();
        assertThat(drift.summary()).isEqualTo(new ProjectDrift.Summary(1, 1, 1, 1));
        assertThat(drift.files())
                .extracting(ProjectDrift.Entry::path, ProjectDrift.Entry::state)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("README.md", ProjectDrift.STATE_DELETED),
                        org.assertj.core.groups.Tuple.tuple("notes.txt", ProjectDrift.STATE_ADDED),
                        org.assertj.core.groups.Tuple.tuple("src/A.java", ProjectDrift.STATE_MODIFIED));

        ProjectDrift.Entry modified = entry(drift, "src/A.java");
        assertThat(modified.expectedSha256()).isEqualTo(sha("old a"));
        assertThat(modified.localSha256()).isEqualTo(sha("edited a"));

        ProjectDrift.Entry deleted = entry(drift, "README.md");
        assertThat(deleted.expectedSha256()).isEqualTo(sha("old readme"));
        assertThat(deleted.localSha256()).isNull();

        ProjectDrift.Entry added = entry(drift, "notes.txt");
        assertThat(added.expectedSha256()).isNull();
        assertThat(added.localSha256()).isEqualTo(sha("user notes"));
    }

    @Test
    void identicalDirectoryIsInSync() {
        Map<String, String> local = Map.of(
                "README.md", sha("old readme"),
                "pom.xml", sha("old pom"),
                "src/A.java", sha("old a"));

        ProjectDrift drift = ProjectDrift.compute("job-1", "plan-hash", "/projects/demo", parse(REPORT), local);

        assertThat(drift.inSync()).isTrue();
        assertThat(drift.files()).isEmpty();
        assertThat(drift.summary()).isEqualTo(new ProjectDrift.Summary(3, 0, 0, 0));
    }

    @Test
    void missingDirectoryFilesAreAllDeleted() {
        ProjectDrift drift = ProjectDrift.compute("job-1", null, "/projects/demo", parse(REPORT), Map.of());

        assertThat(drift.inSync()).isFalse();
        assertThat(drift.summary()).isEqualTo(new ProjectDrift.Summary(0, 0, 3, 0));
        assertThat(drift.files()).allSatisfy(entry -> assertThat(entry.state()).isEqualTo(ProjectDrift.STATE_DELETED));
    }

    private static ProjectDrift.Entry entry(ProjectDrift drift, String path) {
        return drift.files().stream()
                .filter(entry -> entry.path().equals(path))
                .findFirst()
                .orElseThrow();
    }

    private static JsonNode parse(String json) {
        return Json.parseJson(json);
    }

    private static String sha(String value) {
        return Sha256.hex(value.getBytes(StandardCharsets.UTF_8));
    }
}

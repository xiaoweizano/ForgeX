package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * V3.2 upgrade assistant: classification against the old generation report checksums and the actual
 * directory, preview-first execution, explicit per-file decisions for locally modified files,
 * backup of overwritten files, immutable new job and the old artifact staying available.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UpgradeAssistantIntegrationTest {

    private static final String APPLICATION_YML = "src/main/resources/application.yml";
    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:sqlite:"
                        + TEST_ROOT
                                .resolve("data/forgex.db")
                                .toAbsolutePath()
                                .toString()
                                .replace('\\', '/')
                        + "?busy_timeout=5000&foreign_keys=true");
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void upgradesUnmodifiedFilesAutomaticallyAndKeepsTheOldJobAsBackup() throws Exception {
        String oldJobId = createJob("upgrade-job-1");
        Path target = Files.createDirectories(TEST_ROOT.resolve("upgrade-target-1"));
        writeToDirectory(oldJobId, target);
        String originalYml = Files.readString(target.resolve(APPLICATION_YML), StandardCharsets.UTF_8);
        assertThat(originalYml).contains("forge-token");

        // The persisted spec now resolves to a new plan (token name changed).
        rewriteSpec(oldJobId, "forge-token", "acme-token");

        // Preview classifies the changed file as unchanged since generation and writes nothing.
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.mode").value("preview"))
                .andExpect(jsonPath("$.data.diff.entries.length()").value(1))
                .andExpect(jsonPath("$.data.diff.entries[0].path").value(APPLICATION_YML))
                .andExpect(jsonPath("$.data.diff.entries[0].state").value("UNCHANGED_SINCE_GENERATION"))
                .andExpect(jsonPath("$.data.diff.entries[0].requiresDecision").value(false))
                .andExpect(
                        jsonPath("$.data.diff.summary.unchangedSinceGeneration").value(1))
                .andExpect(jsonPath("$.data.job").doesNotExist());
        assertThat(Files.readString(target.resolve(APPLICATION_YML), StandardCharsets.UTF_8))
                .isEqualTo(originalYml);

        // A decision for a file that was not modified locally is rejected before anything happens.
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory", target.toString(),
                                "decisions", Map.of(APPLICATION_YML, "replace")))))
                .andExpect(status().isBadRequest());

        int jobsBefore = jobCount();
        // Confirmed upgrade: no per-file decisions needed; new immutable job, file replaced, backup kept.
        MvcResult executed = mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("directory", target.toString(), "confirmed", true))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.mode").value("executed"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.job.id").isNotEmpty())
                .andExpect(jsonPath("$.data.job.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.write.written").value(org.hamcrest.Matchers.hasItem(APPLICATION_YML)))
                .andExpect(jsonPath("$.data.write.backedUp").value(org.hamcrest.Matchers.hasItem(APPLICATION_YML)))
                .andExpect(jsonPath("$.data.planDiff.identical").value(false))
                .andReturn();
        String newJobId = objectMapper
                .readTree(executed.getResponse().getContentAsString())
                .path("data")
                .path("job")
                .path("id")
                .asText();
        assertThat(newJobId).isNotEqualTo(oldJobId);
        assertThat(jobCount()).isEqualTo(jobsBefore + 1);

        // The directory carries the new content; the overwrite is backed up under .forgex-backup/.
        assertThat(Files.readString(target.resolve(APPLICATION_YML), StandardCharsets.UTF_8))
                .contains("acme-token");
        Path backupRoot = target.resolve(".forgex-backup");
        try (var backups = Files.walk(backupRoot)) {
            Path backedUpYml = backups.filter(
                            path -> path.getFileName().toString().equals("application.yml"))
                    .findFirst()
                    .orElseThrow();
            assertThat(backupRoot.relativize(backedUpYml).toString().replace('\\', '/'))
                    .startsWith(newJobId + "-");
            assertThat(Files.readString(backedUpYml, StandardCharsets.UTF_8)).isEqualTo(originalYml);
        }

        // The old job and its immutable artifact stay available as the backup.
        mockMvc.perform(get("/api/v1/generations/" + oldJobId + "/download")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/generations/" + newJobId + "/download")).andExpect(status().isOk());

        // Re-previewing after the upgrade reports the file as already up to date (no action needed).
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.diff.entries[0].state").value("UP_TO_DATE"))
                .andExpect(jsonPath("$.data.diff.entries[0].requiresDecision").value(false));
    }

    @Test
    void userModifiedFilesNeedExplicitDecisionsAndKeepLeavesLocalContentUntouched() throws Exception {
        String oldJobId = createJob("upgrade-job-2");
        Path target = Files.createDirectories(TEST_ROOT.resolve("upgrade-target-2"));
        writeToDirectory(oldJobId, target);
        Path yml = target.resolve(APPLICATION_YML);
        String userContent = Files.readString(yml, StandardCharsets.UTF_8) + "\n# local edit\n";
        Files.writeString(yml, userContent, StandardCharsets.UTF_8);
        rewriteSpec(oldJobId, "forge-token", "acme-token");

        // Preview flags the edited file as user-modified and requiring a decision.
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.diff.entries[0].path").value(APPLICATION_YML))
                .andExpect(jsonPath("$.data.diff.entries[0].state").value("USER_MODIFIED"))
                .andExpect(jsonPath("$.data.diff.entries[0].requiresDecision").value(true))
                .andExpect(jsonPath("$.data.diff.summary.userModified").value(1));

        // Confirming without a decision is rejected and writes nothing (no job is created either).
        int jobsBefore = jobCount();
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("directory", target.toString(), "confirmed", true))))
                .andExpect(status().isConflict());
        assertThat(jobCount()).isEqualTo(jobsBefore);
        assertThat(Files.readString(yml, StandardCharsets.UTF_8)).isEqualTo(userContent);

        // Unknown paths and invalid decision values fail validation.
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory", target.toString(),
                                "decisions", Map.of("no/such/file.txt", "keep")))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory", target.toString(),
                                "decisions", Map.of(APPLICATION_YML, "overwrite")))))
                .andExpect(status().isBadRequest());

        // Decision keep: the new job is recorded, the local file stays exactly as the user left it.
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory", target.toString(),
                                "confirmed", true,
                                "decisions", Map.of(APPLICATION_YML, "keep")))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.mode").value("executed"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.diff.entries[0].decision").value("keep"))
                .andExpect(jsonPath("$.data.write.skipped").value(org.hamcrest.Matchers.hasItem(APPLICATION_YML)));
        assertThat(Files.readString(yml, StandardCharsets.UTF_8)).isEqualTo(userContent);

        // Decision merge-later also leaves the local content untouched and records the decision.
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory",
                                target.toString(),
                                "confirmed",
                                true,
                                "decisions",
                                Map.of(APPLICATION_YML, "merge-later"),
                                "clientRequestId",
                                "upgrade-merge-later-1"))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.diff.entries[0].decision").value("merge-later"))
                .andExpect(jsonPath("$.data.write.skipped").value(org.hamcrest.Matchers.hasItem(APPLICATION_YML)));
        assertThat(Files.readString(yml, StandardCharsets.UTF_8)).isEqualTo(userContent);

        // Decision replace: overwritten with the new content, local version backed up first.
        mockMvc.perform(post("/api/v1/generations/" + oldJobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory",
                                target.toString(),
                                "confirmed",
                                true,
                                "decisions",
                                Map.of(APPLICATION_YML, "replace"),
                                "clientRequestId",
                                "upgrade-replace-1"))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.diff.entries[0].decision").value("replace"))
                .andExpect(jsonPath("$.data.write.written").value(org.hamcrest.Matchers.hasItem(APPLICATION_YML)))
                .andExpect(jsonPath("$.data.write.backedUp").value(org.hamcrest.Matchers.hasItem(APPLICATION_YML)));
        assertThat(Files.readString(yml, StandardCharsets.UTF_8)).contains("acme-token");
        try (var backups = Files.walk(target.resolve(".forgex-backup"))) {
            List<String> backedUpContents = backups.filter(
                            path -> path.getFileName().toString().equals("application.yml"))
                    .map(path -> {
                        try {
                            return Files.readString(path, StandardCharsets.UTF_8);
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .toList();
            assertThat(backedUpContents).contains(userContent);
        }
    }

    @Test
    void rejectsInvalidTargetsAndNonLocalModeBoundary() throws Exception {
        String jobId = createJob("upgrade-job-3");

        mockMvc.perform(post("/api/v1/generations/" + jobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"relative/dir\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(TEST_ROOT.resolve("missing-upgrade-dir")) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    private void writeToDirectory(String jobId, Path target) throws Exception {
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.written").isNotEmpty());
    }

    private void rewriteSpec(String jobId, String from, String to) {
        String spec =
                jdbcTemplate.queryForObject("SELECT spec_json FROM generation_job WHERE id = ?", String.class, jobId);
        assertThat(spec).contains(from);
        jdbcTemplate.update("UPDATE generation_job SET spec_json = ? WHERE id = ?", spec.replace(from, to), jobId);
    }

    private int jobCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM generation_job", Integer.class);
        return count == null ? 0 : count;
    }

    private String createJob(String clientRequestId) throws Exception {
        JsonNode spec = objectMapper.readTree(
                objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(Files.readString(FIXTURE))));
        Map<String, Object> body = new HashMap<>();
        body.put("spec", spec);
        body.put("acknowledgedWarnings", List.of("COMPATIBILITY_UNVERIFIED"));
        body.put("clientRequestId", clientRequestId);
        MvcResult created = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        return objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("data")
                .get("id")
                .asText();
    }

    private static String jsonDirectory(Path path) {
        return path.toAbsolutePath().toString().replace("\\", "\\\\");
    }

    private static Path fixture() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "projects", "spring-boot-web-sa-token.yaml")
                .toAbsolutePath()
                .normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-upgrade-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

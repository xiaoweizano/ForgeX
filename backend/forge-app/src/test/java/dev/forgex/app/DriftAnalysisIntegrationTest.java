package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * V3.2 drift analysis: read-only comparison of a written project directory against the generation
 * report checksums — in-sync baseline, modified/deleted/added files, ignored platform/build
 * directories and boundary validation.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DriftAnalysisIntegrationTest {

    private static final String APPLICATION_YML = "src/main/resources/application.yml";
    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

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
    void reportsModifiedDeletedAndAddedFilesWhileIgnoringBuildAndBackupDirectories() throws Exception {
        String jobId = createJob("drift-job-1");
        Path target = Files.createDirectories(TEST_ROOT.resolve("drift-target-1"));
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.written").isNotEmpty());
        assertThat(Files.exists(target.resolve("forgex-generation-report.json")))
                .isTrue();

        // Right after writing, the directory matches the report exactly.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/drift")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(jobId))
                .andExpect(jsonPath("$.data.planHash").isNotEmpty())
                .andExpect(jsonPath("$.data.inSync").value(true))
                .andExpect(jsonPath("$.data.files").isEmpty())
                .andExpect(jsonPath("$.data.summary.unchanged").value(org.hamcrest.Matchers.greaterThan(0)));

        // Local changes: one modified file, one deleted file, one added file.
        Path yml = target.resolve(APPLICATION_YML);
        Files.writeString(yml, Files.readString(yml, StandardCharsets.UTF_8) + "\n# local edit\n");
        Files.delete(target.resolve("README.md"));
        Files.writeString(target.resolve("notes.txt"), "my notes", StandardCharsets.UTF_8);

        // Ignored noise: build output, dependency cache, platform backups.
        Files.createDirectories(target.resolve("target/classes"));
        Files.writeString(target.resolve("target/classes/App.class"), "bytecode", StandardCharsets.UTF_8);
        Files.createDirectories(target.resolve("node_modules/pkg"));
        Files.writeString(target.resolve("node_modules/pkg/index.js"), "module", StandardCharsets.UTF_8);
        Files.createDirectories(target.resolve(".forgex-backup/old"));
        Files.writeString(target.resolve(".forgex-backup/old/pom.xml"), "backup", StandardCharsets.UTF_8);

        mockMvc.perform(post("/api/v1/generations/" + jobId + "/drift")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inSync").value(false))
                .andExpect(jsonPath("$.data.summary.modified").value(1))
                .andExpect(jsonPath("$.data.summary.deleted").value(1))
                .andExpect(jsonPath("$.data.summary.added").value(1))
                .andExpect(jsonPath("$.data.files.length()").value(3))
                .andExpect(jsonPath("$.data.files[0].path").value("README.md"))
                .andExpect(jsonPath("$.data.files[0].state").value("DELETED"))
                .andExpect(jsonPath("$.data.files[0].localSha256").doesNotExist())
                .andExpect(jsonPath("$.data.files[1].path").value("notes.txt"))
                .andExpect(jsonPath("$.data.files[1].state").value("ADDED"))
                .andExpect(jsonPath("$.data.files[1].expectedSha256").doesNotExist())
                .andExpect(jsonPath("$.data.files[2].path").value(APPLICATION_YML))
                .andExpect(jsonPath("$.data.files[2].state").value("MODIFIED"))
                .andExpect(jsonPath("$.data.files[2].expectedSha256").isNotEmpty())
                .andExpect(jsonPath("$.data.files[2].localSha256").isNotEmpty());
        String report = mockMvc.perform(post("/api/v1/generations/" + jobId + "/drift")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(report)
                .doesNotContain("target/classes")
                .doesNotContain("node_modules")
                .doesNotContain(".forgex-backup")
                .doesNotContain("forgex-generation-report.json");

        // Analysis is read-only: the local content is untouched.
        assertThat(Files.readString(target.resolve("notes.txt"), StandardCharsets.UTF_8))
                .isEqualTo("my notes");
        assertThat(Files.exists(target.resolve("README.md"))).isFalse();
    }

    @Test
    void rejectsInvalidTargetsAndUnknownJobs() throws Exception {
        String jobId = createJob("drift-job-2");

        mockMvc.perform(post("/api/v1/generations/" + jobId + "/drift")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"relative/dir\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/drift")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(TEST_ROOT.resolve("missing-drift-dir")) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/drift")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations/01ARZ3NDEKTSV4RRFFQ69G5FAV/drift")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(TEST_ROOT) + "\"}"))
                .andExpect(status().isNotFound());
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
            Path root = Files.createTempDirectory("forgex-drift-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

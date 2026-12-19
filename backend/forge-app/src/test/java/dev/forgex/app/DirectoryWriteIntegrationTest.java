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
 * V1.3 local-directory writes: preflight states, explicit per-file conflict decisions, reversible
 * overwrites through automatic backups, and the boundary rules (absolute existing directory, no
 * path escapes).
 */
@SpringBootTest
@AutoConfigureMockMvc
class DirectoryWriteIntegrationTest {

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
    void writesNewFilesThenHandlesConflictsWithExplicitDecisionsAndBackups() throws Exception {
        String jobId = createJob("write-job-1");
        Path target = Files.createDirectories(TEST_ROOT.resolve("project-target"));

        // Preflight: everything is NEW and nothing is written.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(target) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files[?(@.state=='NEW')]").isNotEmpty())
                .andExpect(jsonPath("$.data.files[?(@.state=='CONFLICT')]").isEmpty());
        assertThat(Files.exists(target.resolve("pom.xml"))).isFalse();

        // First write: no conflicts, no decisions needed.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(target) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.written").isNotEmpty())
                .andExpect(jsonPath("$.data.backedUp").isEmpty());
        assertThat(Files.exists(target.resolve("pom.xml"))).isTrue();

        // User edits one file locally; the preflight flags exactly that conflict.
        Path edited = target.resolve("pom.xml");
        Files.writeString(edited, "user-edited content", StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(target) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files[?(@.path=='pom.xml')].state").value("CONFLICT"));

        // Conflicted write without a decision is rejected before touching anything.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(target) + "\"}"))
                .andExpect(status().isConflict());

        // Explicit overwrite: the previous content is backed up and reversible.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory", target.toString(),
                                "decisions", Map.of("pom.xml", "overwrite")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.backedUp").value(org.hamcrest.Matchers.hasItem("pom.xml")))
                .andExpect(jsonPath("$.data.written").value(org.hamcrest.Matchers.hasItem("pom.xml")));
        assertThat(Files.readString(edited, StandardCharsets.UTF_8)).contains("<project");
        Path backupRoot = target.resolve(".forgex-backup");
        assertThat(Files.isDirectory(backupRoot)).isTrue();
        try (var backups = Files.walk(backupRoot)) {
            Path backedUpPom = backups.filter(
                            path -> path.getFileName().toString().equals("pom.xml"))
                    .findFirst()
                    .orElseThrow();
            assertThat(Files.readString(backedUpPom, StandardCharsets.UTF_8)).isEqualTo("user-edited content");
        }

        // Explicit skip leaves the user's file untouched.
        Files.writeString(edited, "user-edited again", StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory", target.toString(),
                                "decisions", Map.of("pom.xml", "skip")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.skipped").value(org.hamcrest.Matchers.hasItem("pom.xml")));
        assertThat(Files.readString(edited, StandardCharsets.UTF_8)).isEqualTo("user-edited again");
    }

    @Test
    void rejectsInvalidTargetsAndPathEscapes() throws Exception {
        String jobId = createJob("write-job-2");

        // Relative paths and nonexistent directories are rejected.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"relative/dir\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directory\":\"" + jsonDirectory(TEST_ROOT.resolve("does-not-exist")) + "\"}"))
                .andExpect(status().isBadRequest());

        // Unknown decision targets fail validation.
        Path target = Files.createDirectories(TEST_ROOT.resolve("write-job-2-target"));
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/write")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "directory", target.toString(),
                                "decisions", Map.of("no/such/file.txt", "overwrite")))))
                .andExpect(status().isBadRequest());
    }

    private String createJob(String clientRequestId) throws Exception {
        JsonNode spec = objectMapper.readTree(
                objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(Files.readString(FIXTURE))));
        MvcResult created = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "spec", spec,
                                "acknowledgedWarnings", java.util.List.of("COMPATIBILITY_UNVERIFIED"),
                                "clientRequestId", clientRequestId))))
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
            Path root = Files.createTempDirectory("forgex-write-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

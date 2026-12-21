package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Sprint 5 web workflow: create → detail → preview → download → report, plus idempotency/blocks. */
@SpringBootTest
@AutoConfigureMockMvc
class GenerationWorkflowTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void createPreviewDownloadAndReport() throws Exception {
        String body = requestBody(null, "client-req-1");

        MvcResult created = mockMvc.perform(post("/api/v1/generations")
                        .param("X-Trace-Id", "wf-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.template.id").value("org.forgex.template.spring-boot-web"))
                .andExpect(jsonPath("$.data.template.version").value("1.0.0"))
                .andExpect(jsonPath("$.data.project.groupId").value("com.acme"))
                .andExpect(jsonPath("$.data.project.artifactId").value("demo-service"))
                .andExpect(jsonPath("$.data.planHash").value(org.hamcrest.Matchers.matchesPattern("^[a-f0-9]{64}$")))
                .andExpect(jsonPath("$.data.artifact.fileName").value("demo-service-0.1.0-SNAPSHOT.zip"))
                .andExpect(jsonPath("$.data.artifact.sha256")
                        .value(org.hamcrest.Matchers.matchesPattern("^[a-f0-9]{64}$")))
                .andExpect(jsonPath("$.data.previewAvailable").value(true))
                .andExpect(jsonPath("$.data.reportAvailable").value(true))
                .andExpect(jsonPath("$.data.requestedBy").value("local-operator"))
                .andReturn();

        JsonNode job = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("data");
        String jobId = job.get("id").asText();

        // Detail
        mockMvc.perform(get("/api/v1/generations/" + jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.planHash").value(job.get("planHash").asText()));

        // Preview
        MvcResult preview = mockMvc.perform(get("/api/v1/generations/" + jobId + "/preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.planHash").value(job.get("planHash").asText()))
                .andExpect(jsonPath("$.data.tree.length()").isNumber())
                .andExpect(jsonPath("$.data.files.length()").isNumber())
                .andReturn();
        JsonNode previewBody = objectMapper.readTree(preview.getResponse().getContentAsString());
        assertThat(previewBody.get("data").get("files").toString()).contains("pom.xml");

        // Download
        MvcResult download = mockMvc.perform(get("/api/v1/generations/" + jobId + "/download"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                                "Content-Disposition", "attachment; filename=\"demo-service-0.1.0-SNAPSHOT.zip\""))
                .andExpect(header().string(
                                "X-Artifact-SHA256",
                                job.get("artifact").get("sha256").asText()))
                .andReturn();
        byte[] zip = download.getResponse().getContentAsByteArray();
        assertThat(zip.length).isGreaterThan(0);
        assertThat(zipEntries(zip))
                .contains(
                        "pom.xml",
                        "src/main/java/com/acme/demo/Application.java",
                        "src/main/java/com/acme/demo/auth/SaTokenAuthenticationConfig.java",
                        "forgex-generation-report.json");

        // Report
        mockMvc.perform(get("/api/v1/generations/" + jobId + "/report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.planHash").value(job.get("planHash").asText()))
                .andExpect(jsonPath("$.data.files.length()").isNumber());
    }

    @Test
    void searchFiltersJobsByFreeTextQuery() throws Exception {
        mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(null, "client-search-1")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // A second job with a distinct artifact id gives the search something to separate.
        var yaml = new org.yaml.snakeyaml.Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = yaml.load(Files.readString(FIXTURE));
        @SuppressWarnings("unchecked")
        Map<String, Object> project = (Map<String, Object>) spec.get("project");
        project.put("artifactId", "search-target");
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("spec", spec);
        body.put("acknowledgedWarnings", java.util.List.of("CAPABILITY_FEATURE_GAP"));
        body.put("clientRequestId", "client-search-2");
        mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/generations").param("q", "search-target"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].project.artifactId").value("search-target"));

        mockMvc.perform(get("/api/v1/generations").param("q", "no-such-artifact-anywhere"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));

        // Blank query behaves like no filter at all.
        mockMvc.perform(get("/api/v1/generations").param("q", "  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").isNumber());
    }

    @Test
    void comparesTwoGenerationPlanSnapshots() throws Exception {
        MvcResult first = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(null, "client-compare-1")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        String firstId = objectMapper
                .readTree(first.getResponse().getContentAsString())
                .get("data")
                .get("id")
                .asText();

        // A different provider configuration changes the frozen capability configuration, so the
        // second plan differs while the template stays unchanged.
        var yaml = new org.yaml.snakeyaml.Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = yaml.load(Files.readString(FIXTURE));
        @SuppressWarnings("unchecked")
        Map<String, Object> capability = (Map<String, Object>) ((java.util.List<?>) spec.get("capabilities")).get(0);
        @SuppressWarnings("unchecked")
        Map<String, Object> configuration = (Map<String, Object>) capability.get("configuration");
        configuration.put("tokenName", "different-token");
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("spec", spec);
        body.put("acknowledgedWarnings", java.util.List.of("CAPABILITY_FEATURE_GAP"));
        body.put("clientRequestId", "client-compare-2");
        MvcResult second = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        String secondId = objectMapper
                .readTree(second.getResponse().getContentAsString())
                .get("data")
                .get("id")
                .asText();

        mockMvc.perform(get("/api/v1/generations/" + firstId + "/compare/" + secondId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.identical").value(false))
                .andExpect(jsonPath("$.data.template.kind").value("unchanged"))
                .andExpect(jsonPath("$.data.capabilities[0].kind").value("changed"))
                .andExpect(jsonPath("$.data.capabilities[0].capability").value("authentication"))
                .andExpect(jsonPath("$.data.capabilities[0].leftConfiguration")
                        .value(org.hamcrest.Matchers.containsString("forge-token")))
                .andExpect(jsonPath("$.data.capabilities[0].rightConfiguration")
                        .value(org.hamcrest.Matchers.containsString("different-token")))
                // Spring's jsonPath().value(emptyList) unwraps an empty JSONArray to null; length()
                // asserts are deterministic for the empty-diff case.
                .andExpect(jsonPath("$.data.dependencies.length()").value(0))
                .andExpect(jsonPath("$.data.files.length()").value(0));

        mockMvc.perform(get("/api/v1/generations/" + firstId + "/compare/01BBBBBBBBBBBBBBBBBBBBBBBB"))
                .andExpect(status().isNotFound());
    }

    @Test
    void regeneratePreviewsDiffThenCreatesANewJobOnConfirmation() throws Exception {
        MvcResult first = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(null, "client-regen-1")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        String jobId = objectMapper
                .readTree(first.getResponse().getContentAsString())
                .get("data")
                .get("id")
                .asText();

        // Preview: same deterministic resolution, so the diff against the snapshot is identical.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.mode").value("preview"))
                .andExpect(jsonPath("$.data.status").value("warning"))
                .andExpect(jsonPath("$.data.diff.identical").value(true))
                .andExpect(jsonPath("$.data.job").doesNotExist());

        // Unknown job id is a 404 in both modes.
        mockMvc.perform(post("/api/v1/generations/01BBBBBBBBBBBBBBBBBBBBBBBB/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        // Confirmation executes and creates a fresh job; the old artifact stays intact.
        MvcResult executed = mockMvc.perform(post("/api/v1/generations/" + jobId + "/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("confirmed", true, "clientRequestId", "client-regen-2"))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.mode").value("executed"))
                .andExpect(jsonPath("$.data.diff.identical").value(true))
                .andExpect(jsonPath("$.data.job.id").isNotEmpty())
                .andReturn();
        String regeneratedId = objectMapper
                .readTree(executed.getResponse().getContentAsString())
                .get("data")
                .get("job")
                .get("id")
                .asText();
        assertThat(regeneratedId).isNotEqualTo(jobId);

        mockMvc.perform(get("/api/v1/generations/" + regeneratedId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        mockMvc.perform(get("/api/v1/generations/" + jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    void createIsIdempotentByClientRequestId() throws Exception {
        String body = requestBody(null, "client-req-idem");
        MvcResult first = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn();
        MvcResult second = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn();

        JsonNode firstData =
                objectMapper.readTree(first.getResponse().getContentAsString()).get("data");
        JsonNode secondData =
                objectMapper.readTree(second.getResponse().getContentAsString()).get("data");
        assertThat(secondData.get("id").asText()).isEqualTo(firstData.get("id").asText());
        assertThat(secondData.get("planHash").asText())
                .isEqualTo(firstData.get("planHash").asText());
    }

    @Test
    void blockedJobPersistsDiagnosticsAndHasNoArtifact() throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = yaml.load(Files.readString(FIXTURE));
        @SuppressWarnings("unchecked")
        Map<String, Object> template = (Map<String, Object>) spec.get("template");
        template.put("id", "org.forgex.template.does-not-exist");

        MvcResult created = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("spec", spec))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("BLOCKED"))
                .andExpect(jsonPath("$.data.diagnostics[0].code").value("TEMPLATE_NOT_FOUND"))
                .andExpect(jsonPath("$.data.artifact").doesNotExist())
                .andExpect(jsonPath("$.data.previewAvailable").value(false))
                .andReturn();
        String jobId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("data")
                .get("id")
                .asText();

        mockMvc.perform(get("/api/v1/generations/" + jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("BLOCKED"))
                .andExpect(jsonPath("$.data.errorCode").value("TEMPLATE_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/generations/" + jobId + "/download")).andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/generations/" + jobId + "/preview")).andExpect(status().isConflict());
    }

    @Test
    void listFiltersByStatusAndPaginates() throws Exception {
        mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(null, "client-req-list")))
                .andExpect(status().isAccepted());

        mockMvc.perform(get("/api/v1/generations").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isArray())
                .andExpect(jsonPath("$.data.page.size").value(5));

        mockMvc.perform(get("/api/v1/generations").param("status", "COMPLETED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].status").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/generations").param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void unknownJobIsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/generations/01JZZZZZZZZZZZZZZZZZZZZZZZ")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/generations/not-a-ulid")).andExpect(status().isBadRequest());
    }

    private String requestBody(String templateId, String clientRequestId) throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = yaml.load(Files.readString(FIXTURE));
        if (templateId != null) {
            @SuppressWarnings("unchecked")
            Map<String, Object> template = (Map<String, Object>) spec.get("template");
            template.put("id", templateId);
        }
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("spec", spec);
        body.put("acknowledgedWarnings", java.util.List.of("CAPABILITY_FEATURE_GAP"));
        if (clientRequestId != null) {
            body.put("clientRequestId", clientRequestId);
        }
        return objectMapper.writeValueAsString(body);
    }

    private static java.util.List<String> zipEntries(byte[] zip) throws IOException {
        java.util.List<String> names = new java.util.ArrayList<>();
        try (ZipInputStream stream = new ZipInputStream(new ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    names.add(entry.getName());
                }
            }
        }
        return names;
    }

    private static Path fixture() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "projects", "spring-boot-web-sa-token.yaml")
                .toAbsolutePath()
                .normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-workflow-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create workflow test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}

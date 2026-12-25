package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageInvalidException;
import dev.forgex.core.packages.PackageLifecycleService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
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
 * V3.3 template migration recipes (ADR-047): a newer template version declares advisory migration
 * hints that the regenerate and upgrade previews surface when a job's template version crosses the
 * recipe's ranges; malformed ranges are rejected at import.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TemplateMigrationIntegrationTest {

    private static final String TEMPLATE_ID = "org.forgex.template.spring-boot-web";
    private static final Path TEST_ROOT = createTestRoot();

    private static final String MIGRATION_RECIPE = """

        migrations:
          - from: ">=1.0.0 <2.0.0"
            to: ">=2.0.0 <3.0.0"
            notes: "Configuration moved into a dedicated config directory."
            renamedFiles:
              - from: "src/main/resources/application.yml"
                to: "config/application.yml"
            removedFiles:
              - "config/legacy.properties"
            newParameters:
              - name: "serverPort"
                description: "HTTP port; defaults to 8080."
        """;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    PackageImportService importService;

    @Autowired
    PackageLifecycleService lifecycleService;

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
    void surfacesMigrationRecipesWhenTheTemplateVersionCrossesARange() throws Exception {
        lifecycleService.enable(PackageType.TEMPLATE, TEMPLATE_ID, "1.0.0", "test", null);
        String jobId = createJob("migration-job-1");

        // Same template version: no migration recipes apply.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.mode").value("preview"))
                .andExpect(jsonPath("$.data.migrations").isEmpty());

        // A newer template version (2.0.0) with a migration recipe is published and enabled.
        importAndEnableTemplate("2.0.0", MIGRATION_RECIPE);

        // The template version catalog exposes each version's manifest recipes (advisory data).
        mockMvc.perform(get("/api/v1/templates/" + TEMPLATE_ID + "/versions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].version").value("2.0.0"))
                .andExpect(jsonPath("$.data.items[0].migrations.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].migrations[0].from").value(">=1.0.0 <2.0.0"))
                .andExpect(jsonPath("$.data.items[0].migrations[0].to").value(">=2.0.0 <3.0.0"))
                .andExpect(jsonPath("$.data.items[0].migrations[0].notes")
                        .value("Configuration moved into a dedicated config directory."))
                .andExpect(jsonPath("$.data.items[0].migrations[0].renamedFiles[0].to")
                        .value("config/application.yml"))
                .andExpect(jsonPath("$.data.items[0].migrations[0].removedFiles[0]")
                        .value("config/legacy.properties"))
                .andExpect(jsonPath("$.data.items[0].migrations[0].newParameters[0].name")
                        .value("serverPort"))
                .andExpect(jsonPath("$.data.items[1].version").value("1.0.0"))
                .andExpect(jsonPath("$.data.items[1].migrations").isEmpty());

        // Regenerate preview surfaces the recipe as advisory data.
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.migrations.length()").value(1))
                .andExpect(jsonPath("$.data.migrations[0].fromRange").value(">=1.0.0 <2.0.0"))
                .andExpect(jsonPath("$.data.migrations[0].toRange").value(">=2.0.0 <3.0.0"))
                .andExpect(jsonPath("$.data.migrations[0].notes")
                        .value("Configuration moved into a dedicated config directory."))
                .andExpect(jsonPath("$.data.migrations[0].renamedFiles[0].from")
                        .value("src/main/resources/application.yml"))
                .andExpect(jsonPath("$.data.migrations[0].renamedFiles[0].to").value("config/application.yml"))
                .andExpect(jsonPath("$.data.migrations[0].removedFiles[0]").value("config/legacy.properties"))
                .andExpect(
                        jsonPath("$.data.migrations[0].newParameters[0].name").value("serverPort"));

        // The upgrade preview carries the same recipes alongside its file-level diff.
        Path target = Files.createDirectories(TEST_ROOT.resolve("migration-target"));
        mockMvc.perform(post("/api/v1/generations/" + jobId + "/upgrade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("directory", target.toString()))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.mode").value("preview"))
                .andExpect(jsonPath("$.data.migrations.length()").value(1))
                .andExpect(jsonPath("$.data.migrations[0].notes")
                        .value("Configuration moved into a dedicated config directory."))
                .andExpect(jsonPath("$.data.migrations[0].renamedFiles[0].to").value("config/application.yml"));
    }

    @Test
    void rejectsMigrationRecipesWithUnparseableRanges() throws IOException {
        byte[] archive = templateArchive("2.5.0", """

            migrations:
              - from: "not-a-range"
                to: ">=2.0.0 <3.0.0"
                notes: "Broken range."
            """);

        Throwable error = catchThrowable(() -> importService.importPackage(new ImportCommand(
                PackageType.TEMPLATE, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false)));

        assertThat(error).isInstanceOf(PackageInvalidException.class);
        PackageInvalidException invalid = (PackageInvalidException) error;
        assertThat(invalid.report().diagnostics())
                .anySatisfy(diagnostic -> assertThat(diagnostic.code()).isEqualTo("MIGRATION_RANGE_INVALID"));
    }

    private String createJob(String clientRequestId) throws Exception {
        Map<String, Object> project = new LinkedHashMap<>();
        project.put("groupId", "com.acme");
        project.put("artifactId", "migrate-web");
        project.put("name", "Migrate Web");
        project.put("description", "Template migration fixture.");
        project.put("packageName", "com.acme.migrate");
        project.put("version", "0.1.0");
        project.put("javaVersion", "21");
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("schemaVersion", "1");
        spec.put("project", project);
        spec.put("template", Map.of("id", TEMPLATE_ID, "versionRange", ">=1.0.0 <3.0.0"));
        spec.put("build", Map.of("system", "maven", "toolVersion", "3.9.x"));
        spec.put("capabilities", List.of());
        spec.put("parameters", Map.of("serverPort", 8080));
        spec.put("output", Map.of("fileName", "migrate-web"));
        MvcResult created = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "spec", spec,
                                "acknowledgedWarnings", List.of("COMPATIBILITY_UNVERIFIED"),
                                "clientRequestId", clientRequestId))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.template.version").value("1.0.0"))
                .andReturn();
        return objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();
    }

    private void importAndEnableTemplate(String version, String migrationsYaml) throws IOException {
        byte[] archive = templateArchive(version, migrationsYaml);
        var result = importService.importPackage(new ImportCommand(
                PackageType.TEMPLATE, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false));
        assertThat(result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
        lifecycleService.enable(PackageType.TEMPLATE, TEMPLATE_ID, version, "test", null);
    }

    private byte[] templateArchive(String version, String migrationsYaml) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        Path root = repo("examples/packages/templates/spring-boot-web");
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(file -> {
                try {
                    files.put(root.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        String manifest = new String(files.get("template.yaml"), StandardCharsets.UTF_8)
                .replaceFirst("(?m)^version: 1\\.0\\.0$", "version: " + version);
        if (!manifest.contains("version: " + version)) {
            throw new IllegalStateException("Could not bump template version");
        }
        files.put("template.yaml", (manifest + migrationsYaml).getBytes(StandardCharsets.UTF_8));
        return DeterministicZip.build(files);
    }

    private static Path repo(String relative) {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, relative).toAbsolutePath().normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-migration-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

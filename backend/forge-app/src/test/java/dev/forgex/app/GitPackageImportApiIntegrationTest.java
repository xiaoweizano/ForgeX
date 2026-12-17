package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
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
 * Sprint 20 Git package import (ADR-015): fetch a package from a local git repository pinned to a
 * commit through the public API, verify provenance recording and the policy rejections.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GitPackageImportApiIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private static final Path TEST_ROOT = createTestRoot();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
        registry.add("forgex.git.timeout-seconds", () -> "60");
    }

    private String repositoryUrl;
    private String providerCommit;
    private String templateRepositoryUrl;
    private String templateCommit;

    @BeforeAll
    void createRepositories() throws Exception {
        Assumptions.assumeTrue(exitCode("git", "--version") == 0, "git executable is required");
        Path providerRepo =
                repositoryFromExample("provider-repo", "providers", "sa-token", "provider.yaml", "9.9.9-git.1");
        providerCommit = git(providerRepo, "rev-parse", "HEAD").trim();
        repositoryUrl = providerRepo.toUri().toString();

        Path templateRepo =
                repositoryFromExample("template-repo", "templates", "java-basic", "template.yaml", "9.9.9-git.1");
        templateCommit = git(templateRepo, "rev-parse", "HEAD").trim();
        templateRepositoryUrl = templateRepo.toUri().toString();
    }

    @Test
    void gitImportProviderRecordsProvenanceAndStartsUntrusted() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/packages/git-import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "provider",
                                "repositoryUrl", repositoryUrl,
                                "commit", providerCommit))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.packageType").value("provider"))
                .andExpect(jsonPath("$.data.id").value("org.forgex.auth.sa-token"))
                .andExpect(jsonPath("$.data.version").value("9.9.9-git.1"))
                .andExpect(jsonPath("$.data.validationStatus").value("VALID"))
                .andExpect(jsonPath("$.data.lifecycleStatus").value("DISABLED"))
                .andExpect(jsonPath("$.data.trustLevel").value("UNTRUSTED"))
                .andReturn();

        String instanceId = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("instanceId")
                .asText();

        Map<String, Object> source = jdbcTemplate.queryForMap(
                "SELECT source_type, source_uri, source_revision FROM package_source WHERE instance_id = ?",
                instanceId);
        assertThat(source.get("source_type")).isEqualTo("GIT");
        assertThat(source.get("source_uri")).isEqualTo(repositoryUrl);
        assertThat(source.get("source_revision")).isEqualTo(providerCommit);
    }

    @Test
    void gitImportTemplateEndToEnd() throws Exception {
        mockMvc.perform(post("/api/v1/packages/git-import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "template",
                                "repositoryUrl", templateRepositoryUrl,
                                "commit", templateCommit))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.packageType").value("template"))
                .andExpect(jsonPath("$.data.id").value("org.forgex.template.java-basic"))
                .andExpect(jsonPath("$.data.version").value("9.9.9-git.1"))
                .andExpect(jsonPath("$.data.lifecycleStatus").value("DISABLED"));
    }

    @Test
    void rejectsRefInsteadOfFullSha() throws Exception {
        mockMvc.perform(post("/api/v1/packages/git-import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "provider",
                                "repositoryUrl", repositoryUrl,
                                "commit", "main"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void rejectsPlainHttpScheme() throws Exception {
        mockMvc.perform(post("/api/v1/packages/git-import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "provider",
                                "repositoryUrl", "http://example.com/repo.git",
                                "commit", providerCommit))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void rejectsUnknownType() throws Exception {
        mockMvc.perform(post("/api/v1/packages/git-import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "capability",
                                "repositoryUrl", repositoryUrl,
                                "commit", providerCommit))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("type must be 'provider' or 'template'."));
    }

    @Test
    void reportsUnavailableForUnknownCommit() throws Exception {
        mockMvc.perform(post("/api/v1/packages/git-import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "provider",
                                "repositoryUrl", repositoryUrl,
                                "commit", "ffffffffffffffffffffffffffffffffffffffff"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GIT_SOURCE_UNAVAILABLE"));
    }

    /** Copies a shipped example package into a fresh git repository with a bumped version. */
    private Path repositoryFromExample(
            String repoName, String family, String packageName, String manifestName, String version) throws Exception {
        Path root = Paths.get(System.getProperty("forgex.repo.root", "../.."))
                .toAbsolutePath()
                .normalize();
        Path example = Paths.get(root.toString(), "examples", "packages", family, packageName);
        Path repo = TEST_ROOT.resolve(repoName);
        try (var walk = Files.walk(example)) {
            for (Path source : walk.filter(Files::isRegularFile).toList()) {
                Path target = repo.resolve(example.relativize(source).toString());
                Files.createDirectories(target.getParent());
                Files.copy(source, target);
            }
        }
        // The built-in packages are seeded from the same examples; bump the version so this import
        // installs a fresh instance instead of returning an idempotent re-import.
        Path manifest = repo.resolve(manifestName);
        String original = Files.readString(manifest, StandardCharsets.UTF_8);
        Files.writeString(manifest, original.replace("version: 1.0.0", "version: " + version), StandardCharsets.UTF_8);

        git(repo, "init");
        git(repo, "add", "-A");
        git(repo, "-c", "user.name=forge-test", "-c", "user.email=forge-test@example.com", "commit", "-m", "fixture");
        return repo;
    }

    private static String git(Path directory, String... args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .start();
        String output;
        try (var stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        org.assertj.core.api.Assertions.assertThat(finished)
                .as("git " + String.join(" ", args))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(process.exitValue())
                .as("git " + String.join(" ", args) + ": " + output)
                .isZero();
        return output;
    }

    private static int exitCode(String... command) {
        try {
            Process process = new ProcessBuilder(command).start();
            process.getInputStream().readAllBytes();
            return process.waitFor(10, TimeUnit.SECONDS) ? process.exitValue() : -1;
        } catch (IOException | InterruptedException e) {
            return -1;
        }
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-git-import-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}

package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageLifecycleService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Compatibility harness (V1.1): every project fixture in {@code examples/projects} is resolved and
 * generated against the packaged example providers, so a new family or provider combination is
 * automatically exercised end to end without hand-writing another integration test. Generated ZIPs
 * land in {@code target/compatibility/} for optional Maven acceptance builds.
 *
 * <p>Because the registry keeps a single enabled version per package id, the harness re-enables
 * the version each fixture needs before resolving it.
 */
@SpringBootTest
@Execution(ExecutionMode.SAME_THREAD)
class CompatibilityHarnessTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path OUTPUT_DIR = Paths.get("target", "compatibility").toAbsolutePath();

    /** provider id + exact version range → the examples directory that ships it. */
    private static final Map<String, String> PROVIDER_DIRECTORIES = Map.ofEntries(
            Map.entry("org.forgex.auth.sa-token@2.0.1", "sa-token-full"),
            Map.entry("org.forgex.auth.sa-token@2.2.0", "sa-token-mybatis"),
            Map.entry("org.forgex.authorization.rbac@1.0.0", "rbac"),
            Map.entry("org.forgex.authorization.rbac@1.2.0", "rbac-mybatis-plus"),
            Map.entry("org.forgex.data-scope.mybatis-plus@1.2.0", "data-scope-mybatis-plus"),
            Map.entry("org.forgex.auth.spring-security@1.0.0", "spring-security"),
            Map.entry("org.forgex.audit.http@1.0.0", "audit-http"),
            Map.entry("org.forgex.cache.caffeine@1.0.0", "caffeine"),
            Map.entry("org.forgex.documentation.springdoc@1.0.0", "springdoc"),
            Map.entry("org.forgex.migration.flyway@1.0.0", "flyway"),
            Map.entry("org.forgex.scaffold.crud-jpa@1.0.0", "crud-jpa"),
            Map.entry("org.forgex.scaffold.crud-node@1.0.0", "crud-node"),
            Map.entry("org.forgex.ci.github-actions@1.0.0", "ci-github-actions"),
            Map.entry("org.forgex.sdk.api-client@1.0.0", "api-sdk"),
            Map.entry("org.forgex.scaffold.crud-python@1.0.0", "crud-python"),
            Map.entry("org.forgex.deploy.docker@1.0.0", "deploy-docker"),
            Map.entry("org.forgex.observability.node@1.0.0", "observability-node"),
            Map.entry("org.forgex.observability.python@1.0.0", "observability-python"),
            Map.entry("org.forgex.observability.go@1.0.0", "observability-go"),
            Map.entry("org.forgex.scaffold.crud-go@1.0.0", "crud-go"),
            Map.entry("org.forgex.tracing.node@1.0.0", "tracing-node"),
            Map.entry("org.forgex.tracing.python@1.0.0", "tracing-python"),
            Map.entry("org.forgex.tracing.go@1.0.0", "tracing-go"),
            Map.entry("org.forgex.scaffold.crud-dotnet@1.0.0", "crud-dotnet"),
            Map.entry("org.forgex.observability.dotnet@1.0.0", "observability-dotnet"),
            Map.entry("org.forgex.tracing.dotnet@1.0.0", "tracing-dotnet"));

    @Autowired
    PackageImportService importService;

    @Autowired
    PackageLifecycleService lifecycleService;

    @Autowired
    Resolver resolver;

    @Autowired
    Generator generator;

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

    static List<String> fixtures() throws IOException {
        List<String> names = new ArrayList<>();
        try (Stream<Path> paths = Files.list(repo("examples/projects"))) {
            paths.filter(path -> path.getFileName().toString().endsWith(".yaml"))
                    .sorted()
                    .forEach(path -> names.add(path.getFileName().toString()));
        }
        return names;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void resolvesAndGeneratesEveryProjectFixture(String fixtureName) throws Exception {
        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(
                new org.yaml.snakeyaml.Yaml().load(Files.readString(repo("examples/projects/" + fixtureName)))));

        importAndEnableTemplate(templateId(spec), spec);
        for (String providerRef : providerRefs(spec)) {
            String directory = PROVIDER_DIRECTORIES.get(providerRef);
            if (directory != null) {
                importAndEnable(PackageType.PROVIDER, "examples/packages/providers/" + directory);
            }
            String[] parts = providerRef.split("@");
            lifecycleService.enable(PackageType.PROVIDER, parts[0], parts[1], "harness", null);
        }

        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("fixture %s diagnostics: %s", fixtureName, outcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        assertThat(generated.files()).isNotEmpty();
        assertThat(generated.files()).containsKey("README.md");

        Files.createDirectories(OUTPUT_DIR);
        String base = fixtureName.replace(".yaml", "");
        Files.write(OUTPUT_DIR.resolve(base + ".zip"), generated.zip());
        System.out.println(
                "HARNESS generated " + base + " (" + generated.files().size() + " files)");
    }

    /* ---------- fixture inspection ---------- */

    private static String templateId(JsonNode spec) {
        return spec.path("template").path("id").asText();
    }

    /** Returns {@code id@versionRange} for every provider the fixture selects. */
    private static List<String> providerRefs(JsonNode spec) {
        List<String> refs = new ArrayList<>();
        spec.path("capabilities").forEach(capability -> {
            JsonNode provider = capability.path("provider");
            if (provider.isObject()) {
                refs.add(provider.path("id").asText() + "@"
                        + provider.path("versionRange").asText());
            }
        });
        return refs;
    }

    private void importAndEnableTemplate(String templateId, JsonNode spec) throws IOException {
        String version = spec.path("template").path("versionRange").asText();
        importAndEnable(
                PackageType.TEMPLATE,
                "examples/packages/templates/" + templateId.substring(templateId.lastIndexOf('.') + 1));
        lifecycleService.enable(PackageType.TEMPLATE, templateId, version, "harness", null);
    }

    /* ---------- shared import helper ---------- */

    private void importAndEnable(PackageType type, String directory) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        Path root = repo(directory);
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(file -> {
                try {
                    files.put(root.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        byte[] archive = DeterministicZip.build(files);
        var result = importService.importPackage(
                new ImportCommand(type, archive, null, PackageSourceType.UPLOAD, null, null, "harness", null, false));
        assertThat(result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
    }

    private static Path repo(String relative) {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, relative).toAbsolutePath().normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-harness-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

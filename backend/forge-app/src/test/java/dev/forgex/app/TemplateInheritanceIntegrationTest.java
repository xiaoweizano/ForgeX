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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Sprint 17: limited, deterministic template inheritance. A child template that extends the Spring
 * Boot Web template layers its files on top of the parent base (child README overrides the
 * parent's, parent-only files survive), the plan records the parent for generator integrity, and
 * double-level inheritance is blocked.
 */
@SpringBootTest
class TemplateInheritanceIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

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

    @Test
    void childTemplateLayersFilesOnTopOfTheParentBase() throws Exception {
        // The builtin parent and the examples copy are byte-identical (drift-guarded), so the
        // child's extends digest recorded from this import matches the seeded parent's digest.
        var parent = importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web");
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-plus");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-web-plus.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();

        // The plan records the parent for generator integrity checks.
        assertThat(outcome.plan().path("parentTemplate").path("id").asText())
                .isEqualTo("org.forgex.template.spring-boot-web");
        assertThat(outcome.plan().path("parentTemplate").path("packageSha256").asText())
                .isEqualTo(parent.manifestSha256());

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        // Parent-only files are inherited.
        assertThat(files).containsKeys("pom.xml", "src/main/java/com/acme/plus/Application.java");
        // Child-only files exist.
        assertThat(files).containsKeys("Dockerfile", "OPERATIONS.md");
        // The child README overrides the inherited one.
        assertThat(text(files.get("README.md"))).contains("spring-boot-web-plus");
        // An inherited file survives untouched.
        assertThat(text(files.get("pom.xml"))).contains("spring-boot-starter-parent");

        Path zipOut = Paths.get("target", "generated-inheritance-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Inheritance project ZIP written to " + zipOut);
    }

    @Test
    void doubleLevelInheritanceIsBlocked() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web");
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-plus");
        importAndEnable(PackageType.TEMPLATE, grandchildTemplate());

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-web-plus.yaml")))));
        ((com.fasterxml.jackson.databind.node.ObjectNode) spec.path("template"))
                .put("id", "org.forgex.template.spring-boot-web-plus-grandchild")
                .put("versionRange", "1.0.0");

        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("blocked");
        assertThat(outcome.diagnostics())
                .anyMatch(diagnostic -> "TEMPLATE_INHERITANCE_TOO_DEEP".equals(diagnostic.code()));
    }

    /**
     * A grandchild package that extends the child template (which itself extends the parent): the
     * resolver must refuse the two-level chain.
     */
    private Map<String, byte[]> grandchildTemplate() throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        Path root = repo("examples/packages/templates/spring-boot-web-plus");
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
                // The package id changes, the extends target now names the child package.
                .replace(
                        "id: org.forgex.template.spring-boot-web-plus",
                        "id: org.forgex.template.spring-boot-web-plus-grandchild")
                .replace(
                        "extends:\n  id: org.forgex.template.spring-boot-web\n",
                        "extends:\n  id: org.forgex.template.spring-boot-web-plus\n");
        files.put("template.yaml", manifest.getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private record ImportedResult(String packageId, String version, String manifestSha256) {}

    private ImportedResult importAndEnable(PackageType type, Map<String, byte[]> files) throws IOException {
        byte[] archive = DeterministicZip.build(files);
        var result = importService.importPackage(
                new ImportCommand(type, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false));
        assertThat(result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
        lifecycleService.enable(
                type, result.record().packageId(), result.record().version(), "test", null);
        return new ImportedResult(
                result.record().packageId(),
                result.record().version(),
                result.record().manifestSha256());
    }

    private ImportedResult importAndEnable(PackageType type, String directory) throws IOException {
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
                new ImportCommand(type, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false));
        assertThat(result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
        lifecycleService.enable(
                type, result.record().packageId(), result.record().version(), "test", null);
        return new ImportedResult(
                result.record().packageId(),
                result.record().version(),
                result.record().manifestSha256());
    }

    private static Path repo(String relative) {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, relative).toAbsolutePath().normalize();
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-inherit-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

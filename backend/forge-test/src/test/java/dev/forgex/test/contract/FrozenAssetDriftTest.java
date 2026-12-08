package dev.forgex.test.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Guards against drift between authoring sources and runtime copies of frozen contracts. */
class FrozenAssetDriftTest {

    private static Path repoRoot() {
        String configured = System.getProperty("forgex.repo.root");
        assertThat(configured)
                .as("forgex.repo.root must be set by Maven Surefire")
                .isNotBlank();
        return Path.of(configured).toAbsolutePath().normalize();
    }

    @Test
    void coreBundledManifestSchemasMatchAuthoringSources() throws IOException {
        Path root = repoRoot();
        for (String name : List.of("provider-manifest.schema.json", "template-manifest.schema.json")) {
            byte[] authoring = Files.readAllBytes(root.resolve("schemas/manifest/" + name));
            byte[] runtime =
                    Files.readAllBytes(root.resolve("backend/forge-core/src/main/resources/schemas/manifest/" + name));
            assertThat(runtime).as("schemas/manifest/" + name).isEqualTo(authoring);
        }
    }

    @Test
    void coreBundledCatalogsAndSpecSchemaMatchAuthoringSources() throws IOException {
        Path root = repoRoot();
        for (String name : List.of("compatibility.yaml", "capabilities.yaml")) {
            byte[] authoring = Files.readAllBytes(root.resolve("catalog/" + name));
            byte[] runtime = Files.readAllBytes(root.resolve("backend/forge-core/src/main/resources/catalog/" + name));
            assertThat(runtime).as("catalog/" + name).isEqualTo(authoring);
        }
        byte[] authoring = Files.readAllBytes(root.resolve("schemas/generation/project-spec.schema.json"));
        byte[] runtime = Files.readAllBytes(
                root.resolve("backend/forge-core/src/main/resources/schemas/generation/project-spec.schema.json"));
        assertThat(runtime).as("schemas/generation/project-spec.schema.json").isEqualTo(authoring);
    }

    @Test
    void builtinPackagesMatchSpecificationExamples() throws IOException {
        Path root = repoRoot();
        // Built-in packages live in per-package subdirectories mirroring examples/packages.
        assertTreesEqual(
                root.resolve("examples/packages/providers/sa-token"),
                root.resolve("backend/forge-app/src/main/resources/builtin-packages/providers/sa-token"));
        assertTreesEqual(
                root.resolve("examples/packages/templates/spring-boot-web"),
                root.resolve("backend/forge-app/src/main/resources/builtin-packages/templates/spring-boot-web"));
        assertTreesEqual(
                root.resolve("examples/packages/templates/java-basic"),
                root.resolve("backend/forge-app/src/main/resources/builtin-packages/templates/java-basic"));
    }

    private static void assertTreesEqual(Path expectedRoot, Path actualRoot) throws IOException {
        TreeSet<String> expected = relativeFiles(expectedRoot);
        TreeSet<String> actual = relativeFiles(actualRoot);
        assertThat(actual).as("file set of " + actualRoot).isEqualTo(expected);
        for (String relative : expected) {
            assertThat(Files.readAllBytes(actualRoot.resolve(relative)))
                    .as(relative)
                    .isEqualTo(Files.readAllBytes(expectedRoot.resolve(relative)));
        }
    }

    private static TreeSet<String> relativeFiles(Path root) throws IOException {
        TreeSet<String> files = new TreeSet<>();
        if (!Files.isDirectory(root)) {
            return files;
        }
        List<Path> walked = new ArrayList<>();
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile).forEach(walked::add);
        }
        for (Path file : walked) {
            files.add(root.relativize(file).toString().replace('\\', '/'));
        }
        return files;
    }
}

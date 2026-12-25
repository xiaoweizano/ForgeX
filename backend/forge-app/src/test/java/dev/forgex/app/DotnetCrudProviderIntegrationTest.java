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
 * V3.4 .NET CRUD scaffolding: the .NET family declares catalog {@code scaffoldingTypes} and the
 * {@code crud-dotnet} provider consumes the same plan {@code scaffolding} block as the Java, Node,
 * Python and Go scaffolders, generating model, repository and service classes per table.
 */
@SpringBootTest
class DotnetCrudProviderIntegrationTest {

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
    void generatesCsharpCrudModulesFromTableMetadata() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/dotnet-web-api");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-dotnet");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/dotnet-web-api-crud.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(outcome.plan()).isNotNull();

        // The plan's scaffolding block carries the .NET family's C# type mapping.
        JsonNode tables = outcome.plan().path("scaffolding");
        assertThat(tables).hasSize(2);
        JsonNode product = tables.get(0);
        assertThat(product.path("className").asText()).isEqualTo("Product");
        assertThat(column(product, "id").path("javaType").asText()).isEqualTo("long");
        assertThat(column(product, "name").path("javaType").asText()).isEqualTo("string");
        assertThat(column(product, "price").path("javaType").asText()).isEqualTo("decimal");
        assertThat(column(product, "active").path("javaType").asText()).isEqualTo("bool");
        assertThat(column(product, "created_at").path("javaType").asText()).isEqualTo("DateTime");
        JsonNode category = tables.get(1);
        assertThat(column(category, "id").path("javaType").asText()).isEqualTo("Guid");
        assertThat(column(category, "description").path("javaType").asText()).isEqualTo("string");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains("dotnet-crud-service.csproj", "Program.cs", "Crud/Product.cs", "Crud/Category.cs");

        String productCs = text(files.get("Crud/Product.cs")).replaceAll("\\s+", " ");
        assertThat(productCs)
                .contains("namespace ForgeX.Crud;")
                .contains("public sealed class Product")
                .contains("public long Id { get; set; }")
                .contains("public string Name { get; set; } = string.Empty;")
                .contains("public decimal Price { get; set; }")
                .contains("public bool Active { get; set; }")
                .contains("public DateTime? CreatedAt { get; set; }")
                .contains("public sealed class ProductRepository")
                .contains("public sealed class ProductService")
                .contains("return (long)_sequence;")
                .contains("Product.name is required");
        String categoryCs = text(files.get("Crud/Category.cs")).replaceAll("\\s+", " ");
        assertThat(categoryCs)
                .contains("public sealed class Category")
                .contains("public Guid Id { get; set; }")
                .contains("public string Title { get; set; } = string.Empty;")
                .contains("public string? Description { get; set; }")
                .contains("return Guid.NewGuid();")
                .contains("Category.title is required");
        assertThat(text(files.get("README.md"))).contains("Scaffolded CRUD").contains("`product`");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-dotnet-crud-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println(".NET CRUD project ZIP written to " + zipOut);
    }

    private static JsonNode column(JsonNode table, String name) {
        for (JsonNode column : table.path("columns")) {
            if (column.path("name").asText().equals(name)) {
                return column;
            }
        }
        throw new AssertionError("Missing column " + name);
    }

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
                new ImportCommand(type, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false));
        assertThat(result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
        lifecycleService.enable(
                type, result.record().packageId(), result.record().version(), "test", null);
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
            Path root = Files.createTempDirectory("forgex-dotnet-crud-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

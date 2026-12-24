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
import dev.forgex.core.resolver.PlanDiagnostic;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * V3.2 non-Java CRUD scaffolding for Python (ADR-046): the {@code crud-python} provider consumes
 * the plan {@code scaffolding} block with column types resolved from the Python family's catalog
 * {@code scaffoldingTypes} mapping and generates a dataclass model, in-memory repository,
 * validating service and pytest suite per table.
 */
@SpringBootTest
class PythonCrudProviderIntegrationTest {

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
    void generatesPythonCrudModulesFromTableMetadata() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/python-pytest-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-python");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/python-pytest-service-crud.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(outcome.plan()).isNotNull();

        // The plan's scaffolding block carries the Python family's type mapping.
        JsonNode tables = outcome.plan().path("scaffolding");
        assertThat(tables).hasSize(2);
        JsonNode product = tables.get(0);
        assertThat(product.path("className").asText()).isEqualTo("Product");
        assertThat(column(product, "id").path("javaType").asText()).isEqualTo("int");
        assertThat(column(product, "id").path("sqlType").asText()).isEqualTo("BIGINT");
        assertThat(column(product, "name").path("javaType").asText()).isEqualTo("str");
        assertThat(column(product, "name").path("sqlType").asText()).isEqualTo("VARCHAR(120)");
        assertThat(column(product, "price").path("javaType").asText()).isEqualTo("float");
        assertThat(column(product, "active").path("javaType").asText()).isEqualTo("bool");
        assertThat(column(product, "created_at").path("javaType").asText()).isEqualTo("str");
        JsonNode category = tables.get(1);
        assertThat(column(category, "id").path("javaType").asText()).isEqualTo("str");
        assertThat(column(category, "id").path("sqlType").asText()).isEqualTo("VARCHAR(36)");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains(
                        "pyproject.toml",
                        "src/main.py",
                        "tests/test_main.py",
                        "src/crud/__init__.py",
                        "src/crud/product.py",
                        "src/crud/category.py",
                        "tests/crud/test_product.py",
                        "tests/crud/test_category.py");

        String productModule = text(files.get("src/crud/product.py"));
        assertThat(productModule)
                .contains("from dataclasses import dataclass")
                .contains("@dataclass")
                .contains("class Product:")
                .contains("id: int")
                .contains("name: str")
                .contains("price: float")
                .contains("active: bool")
                .contains("created_at: str | None = None")
                .contains("class ProductRepository:")
                .contains("class ProductService:")
                .contains("'Product.name is required'")
                .contains("return self._next_sequence");
        String categoryModule = text(files.get("src/crud/category.py"));
        assertThat(categoryModule)
                .contains("class Category:")
                .contains("id: str")
                .contains("title: str")
                .contains("description: str | None = None")
                .contains("return str(self._next_sequence)");

        String productTest = text(files.get("tests/crud/test_product.py"));
        assertThat(productTest)
                .contains("import pytest")
                .contains("from crud.product import Product, ProductService")
                .contains("def test_create_update_and_delete_product() -> None:")
                .contains("name='sample-name',")
                .contains("price=1.0,")
                .contains("active=True,")
                .contains("def test_rejects_product_records_missing_required_columns() -> None:");
        assertThat(text(files.get("tests/crud/test_category.py")))
                .contains("from crud.category import Category, CategoryService")
                .contains("assert created.id == '1'")
                .contains("title='sample-title',");

        String barrel = text(files.get("src/crud/__init__.py"));
        assertThat(barrel)
                .contains("from .product import Product, ProductRepository, ProductService")
                .contains("from .category import Category, CategoryRepository, CategoryService")
                .contains("__all__ = [");
        assertThat(text(files.get("README.md"))).contains("Scaffolded CRUD").contains("`product`");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-python-crud-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Python CRUD project ZIP written to " + zipOut);
    }

    @Test
    void blocksTheProviderOnAJavaTemplateViaFamilyScoping() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-python");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-web-jpa.yaml")))));
        com.fasterxml.jackson.databind.node.ObjectNode specObject =
                (com.fasterxml.jackson.databind.node.ObjectNode) spec;
        JsonNode existingCapabilities = specObject.path("capabilities");
        com.fasterxml.jackson.databind.node.ArrayNode capabilities = existingCapabilities.isArray()
                ? (com.fasterxml.jackson.databind.node.ArrayNode) existingCapabilities
                : specObject.putArray("capabilities");
        com.fasterxml.jackson.databind.node.ObjectNode selection = capabilities.addObject();
        selection.put("capability", "crud-scaffolding");
        selection.put("selection", "primary");
        selection
                .putObject("provider")
                .put("id", "org.forgex.scaffold.crud-python")
                .put("versionRange", "1.0.0");

        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);

        assertThat(outcome.status()).isEqualTo("blocked");
        List<String> codes =
                outcome.diagnostics().stream().map(PlanDiagnostic::code).toList();
        assertThat(codes).contains("PROVIDER_COMPATIBILITY_MISMATCH");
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
            Path root = Files.createTempDirectory("forgex-python-crud-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

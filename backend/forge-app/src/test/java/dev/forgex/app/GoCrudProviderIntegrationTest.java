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
 * V3.4 Go CRUD scaffolding (ADR-048): the Go family declares catalog {@code scaffoldingTypes} and
 * the {@code crud-go} provider consumes the same plan {@code scaffolding} block as the Java, Node
 * and Python scaffolders, generating struct, repository, service and go test files per table.
 */
@SpringBootTest
class GoCrudProviderIntegrationTest {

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
    void generatesGoCrudPackageFromTableMetadata() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/go-http-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-go");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/go-http-service-crud.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(outcome.plan()).isNotNull();

        // The plan's scaffolding block carries the Go family's type mapping.
        JsonNode tables = outcome.plan().path("scaffolding");
        assertThat(tables).hasSize(2);
        JsonNode product = tables.get(0);
        assertThat(product.path("className").asText()).isEqualTo("Product");
        assertThat(column(product, "id").path("javaType").asText()).isEqualTo("int");
        assertThat(column(product, "id").path("sqlType").asText()).isEqualTo("BIGINT");
        assertThat(column(product, "name").path("javaType").asText()).isEqualTo("string");
        assertThat(column(product, "name").path("sqlType").asText()).isEqualTo("VARCHAR(120)");
        assertThat(column(product, "price").path("javaType").asText()).isEqualTo("float64");
        assertThat(column(product, "active").path("javaType").asText()).isEqualTo("bool");
        assertThat(column(product, "created_at").path("javaType").asText()).isEqualTo("string");
        JsonNode category = tables.get(1);
        assertThat(column(category, "id").path("javaType").asText()).isEqualTo("string");
        assertThat(column(category, "id").path("sqlType").asText()).isEqualTo("VARCHAR(36)");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains(
                        "go.mod",
                        "cmd/service/main.go",
                        "cmd/service/main_test.go",
                        "cmd/service/crud/product.go",
                        "cmd/service/crud/product_test.go",
                        "cmd/service/crud/category.go",
                        "cmd/service/crud/category_test.go");

        String productGo = text(files.get("cmd/service/crud/product.go"));
        String productGoCompact = productGo.replaceAll("\\s+", " ");
        assertThat(productGoCompact)
                .contains("package crud")
                .contains("type Product struct {")
                .contains("Id int `json:\"id\"`")
                .contains("Name string `json:\"name\"`")
                .contains("Price float64 `json:\"price\"`")
                .contains("Active bool `json:\"active\"`")
                .contains("CreatedAt string `json:\"createdAt\"`")
                .contains("type ProductRepository struct")
                .contains("func NewProductService() *ProductService")
                .contains("func (r *ProductRepository) nextID() int")
                .contains("return r.nextSequence")
                .contains("Product.name is required");
        String categoryGo = text(files.get("cmd/service/crud/category.go"));
        String categoryGoCompact = categoryGo.replaceAll("\\s+", " ");
        assertThat(categoryGoCompact)
                .contains("type Category struct {")
                .contains("Id string `json:\"id\"`")
                .contains("Title string `json:\"title\"`")
                .contains("Description string `json:\"description\"`")
                .contains("func (r *CategoryRepository) nextID() string")
                .contains("return fmt.Sprintf(\"%d\", r.nextSequence)")
                .contains("Category.title is required");

        String productTest = text(files.get("cmd/service/crud/product_test.go"));
        String productTestCompact = productTest.replaceAll("\\s+", " ");
        assertThat(productTestCompact)
                .contains("package crud")
                .contains("func TestProductCreateUpdateDelete(t *testing.T)")
                .contains("Name: \"sample-name\",")
                .contains("Price: 1.0,")
                .contains("Active: true,")
                .contains("func TestProductRejectsMissingRequiredFields(t *testing.T)");
        String categoryTestCompact =
                text(files.get("cmd/service/crud/category_test.go")).replaceAll("\\s+", " ");
        assertThat(categoryTestCompact)
                .contains("func TestCategoryCreateUpdateDelete(t *testing.T)")
                .contains("if created.Id != \"1\" {")
                .contains("Title: \"sample-title\",");
        assertThat(text(files.get("README.md"))).contains("Scaffolded CRUD").contains("`product`");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-go-crud-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Go CRUD project ZIP written to " + zipOut);
    }

    @Test
    void blocksTheProviderOnAJavaTemplateViaFamilyScoping() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-go");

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
        selection.putObject("provider").put("id", "org.forgex.scaffold.crud-go").put("versionRange", "1.0.0");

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
            Path root = Files.createTempDirectory("forgex-go-crud-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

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
 * V3.2 non-Java CRUD scaffolding (ADR-046): the {@code crud-node} provider consumes the same plan
 * {@code scaffolding} block as {@code crud-jpa}, with column types resolved from the Node family's
 * catalog {@code scaffoldingTypes} mapping, and generates a TypeScript CRUD module per table.
 */
@SpringBootTest
class NodeCrudScaffoldingIntegrationTest {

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
    void generatesTypeScriptCrudModulesFromTableMetadata() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/node-ts-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-node");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/node-ts-service-crud.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(outcome.plan()).isNotNull();

        // The plan's scaffolding block is language-neutral: Node columns carry the TypeScript mapping.
        JsonNode tables = outcome.plan().path("scaffolding");
        assertThat(tables).hasSize(2);
        JsonNode product = tables.get(0);
        assertThat(product.path("className").asText()).isEqualTo("Product");
        assertThat(column(product, "id").path("javaType").asText()).isEqualTo("number");
        assertThat(column(product, "id").path("sqlType").asText()).isEqualTo("BIGINT");
        assertThat(column(product, "name").path("javaType").asText()).isEqualTo("string");
        assertThat(column(product, "name").path("sqlType").asText()).isEqualTo("VARCHAR(120)");
        assertThat(column(product, "price").path("javaType").asText()).isEqualTo("number");
        assertThat(column(product, "active").path("javaType").asText()).isEqualTo("boolean");
        assertThat(column(product, "created_at").path("javaType").asText()).isEqualTo("string");
        JsonNode category = tables.get(1);
        assertThat(column(category, "id").path("javaType").asText()).isEqualTo("string");
        assertThat(column(category, "id").path("sqlType").asText()).isEqualTo("VARCHAR(36)");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains(
                        "package.json",
                        "src/main.ts",
                        "src/crud/index.ts",
                        "src/crud/Product.ts",
                        "src/crud/ProductStore.ts",
                        "src/crud/ProductService.ts",
                        "src/crud/Product.test.ts",
                        "src/crud/Category.ts",
                        "src/crud/CategoryStore.ts",
                        "src/crud/CategoryService.ts",
                        "src/crud/Category.test.ts");

        String productModel = text(files.get("src/crud/Product.ts"));
        assertThat(productModel)
                .contains("export interface Product {")
                .contains("id: number;")
                .contains("name: string;")
                .contains("price: number;")
                .contains("active: boolean;")
                .contains("createdAt?: string | null;")
                .contains("export type ProductInput = Omit<Product, 'id'>;");
        String productStore = text(files.get("src/crud/ProductStore.ts"));
        assertThat(productStore)
                .contains("export class ProductStore")
                .contains("create(input: ProductInput): Product")
                .contains("update(id: string, input: ProductInput): Product | undefined");
        String productService = text(files.get("src/crud/ProductService.ts"));
        assertThat(productService)
                .contains("export class ProductService")
                .contains("'Product.name is required'")
                .contains("'Product.price is required'")
                .contains("'Product.active is required'");
        String productTest = text(files.get("src/crud/Product.test.ts"));
        assertThat(productTest)
                .contains("import test from 'node:test'")
                .contains("creates, updates and deletes product records")
                .contains("rejects product records missing required columns")
                .contains("assert.throws");

        // String primary key (uuid → string) takes the string id branch; nullable columns stay optional.
        String categoryModel = text(files.get("src/crud/Category.ts"));
        assertThat(categoryModel)
                .contains("export interface Category {")
                .contains("id: string;")
                .contains("title: string;")
                .contains("description?: string | null;")
                .contains("export type CategoryInput = Omit<Category, 'id'>;");
        assertThat(text(files.get("src/crud/CategoryStore.ts"))).contains("return String(this.nextSequence);");
        String categoryTest = text(files.get("src/crud/Category.test.ts"));
        assertThat(categoryTest)
                .contains("const input: CategoryInput = {")
                .contains("title: 'sample-title',")
                .doesNotContain("description:");

        String barrel = text(files.get("src/crud/index.ts"));
        assertThat(barrel)
                .contains("export type { Product, ProductInput } from './Product';")
                .contains("export { ProductStore } from './ProductStore';")
                .contains("export { ProductService } from './ProductService';")
                .contains("export type { Category, CategoryInput } from './Category';");
        assertThat(text(files.get("README.md"))).contains("Scaffolded CRUD").contains("`product`");
        assertThat(text(files.get("package.json")))
                .contains("\"test\": \"npm run build && node --test \\\"dist/**/*.test.js\\\"\"");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-node-crud-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Node CRUD project ZIP written to " + zipOut);
    }

    @Test
    void blocksTheProviderOnAJavaTemplateViaFamilyScoping() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-node");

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
                .put("id", "org.forgex.scaffold.crud-node")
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
            Path root = Files.createTempDirectory("forgex-node-crud-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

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
 * V3.2 API contract and client SDK generation (ADR-046): the {@code api-sdk} provider renders an
 * OpenAPI contract and a typed TypeScript SDK from the same plan {@code scaffolding} block that
 * drives the Java CRUD scaffolding; without the selection neither is generated.
 */
@SpringBootTest
class ApiSdkProviderIntegrationTest {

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
    void generatesOpenApiContractAndTypeScriptSdkFromScaffolding() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/flyway");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/api-sdk");

        JsonNode spec = loadSpec("spring-boot-web-jpa-crud-sdk.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains(
                        "sdk/openapi.yaml",
                        "sdk/typescript/package.json",
                        "sdk/typescript/tsconfig.json",
                        "sdk/typescript/src/client.ts",
                        "sdk/typescript/README.md",
                        // The SDK and the Java CRUD scaffolding come from the same plan block.
                        "com/acme/crud/crud/Product.java",
                        "com/acme/crud/crud/ProductController.java");

        String openapi = text(files.get("sdk/openapi.yaml"));
        assertThat(openapi)
                .contains("openapi: 3.0.3")
                .contains("title: \"CRUD Service\"")
                .contains("/api/products:")
                .contains("/api/categorys:")
                .contains("/api/products/{id}:")
                .contains("operationId: listProduct")
                .contains("operationId: createProduct")
                .contains("operationId: getProduct")
                .contains("operationId: updateProduct")
                .contains("operationId: deleteProduct")
                .contains("format: int64")
                .contains("maxLength: 120")
                .contains("nullable: true")
                .contains("format: date-time")
                .contains("$ref: '#/components/schemas/Product'");

        // The contract is valid YAML with the expected paths and schemas.
        JsonNode contract = dev.forgex.core.packages.Json.parseYaml(openapi);
        assertThat(contract.path("openapi").asText()).isEqualTo("3.0.3");
        assertThat(contract.path("info").path("title").asText()).isEqualTo("CRUD Service");
        assertThat(contract.path("paths").has("/api/products")).isTrue();
        assertThat(contract.path("paths").has("/api/products/{id}")).isTrue();
        assertThat(contract.path("paths")
                        .path("/api/products")
                        .path("get")
                        .path("operationId")
                        .asText())
                .isEqualTo("listProduct");
        JsonNode productSchema = contract.path("components").path("schemas").path("Product");
        assertThat(productSchema.path("type").asText()).isEqualTo("object");
        assertThat(productSchema.path("properties").path("id").path("type").asText())
                .isEqualTo("integer");
        assertThat(productSchema.path("properties").path("id").path("format").asText())
                .isEqualTo("int64");
        assertThat(productSchema
                        .path("properties")
                        .path("name")
                        .path("maxLength")
                        .asInt())
                .isEqualTo(120);
        assertThat(productSchema.path("properties").path("price").path("type").asText())
                .isEqualTo("number");
        assertThat(productSchema
                        .path("properties")
                        .path("createdAt")
                        .path("nullable")
                        .asBoolean())
                .isTrue();
        assertThat(productSchema
                        .path("properties")
                        .path("createdAt")
                        .path("format")
                        .asText())
                .isEqualTo("date-time");
        assertThat(productSchema.path("required")).extracting(JsonNode::asText).containsExactly("id", "name", "price");

        String client = text(files.get("sdk/typescript/src/client.ts"));
        assertThat(client)
                .contains("export interface Product {")
                .contains("id: number")
                .contains("name: string")
                .contains("price: number")
                .contains("createdAt?: string | null")
                .contains("export interface Category {")
                .contains("export class ForgeXClient")
                .contains("listProduct(): Promise<Product[]>")
                .contains("getProduct(id: number): Promise<Product>")
                .contains("createProduct(entity: Product): Promise<Product>")
                .contains("updateProduct(id: number, entity: Product): Promise<Product>")
                .contains("deleteProduct(id: number): Promise<void>")
                .contains("'/api/products'")
                .contains("'/api/products/' + encodeURIComponent(String(id))")
                .contains("listCategory(): Promise<Category[]>")
                .contains("'/api/categorys'");

        assertThat(text(files.get("sdk/typescript/package.json")))
                .contains("\"name\": \"crud-service-sdk\"")
                .contains("\"typescript\": \"5.8.3\"")
                .contains("\"@types/node\": \"22.15.3\"");
        assertThat(text(files.get("sdk/typescript/README.md")))
                .contains("TypeScript SDK")
                .contains("listProduct()");
        assertThat(text(files.get("README.md")))
                .contains("## API contract and TypeScript SDK")
                .contains("sdk/openapi.yaml");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-api-sdk-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("API SDK project ZIP written to " + zipOut);
    }

    @Test
    void generatesNothingUnlessTheCapabilityIsSelected() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/flyway");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/api-sdk");

        JsonNode spec = loadSpec("spring-boot-web-jpa-crud.yaml");
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");

        Map<String, byte[]> files = generator.generate(outcome.plan()).files();
        assertThat(files.keySet()).noneMatch(path -> path.startsWith("sdk/"));
        assertThat(text(files.get("README.md"))).doesNotContain("API contract and TypeScript SDK");
    }

    private JsonNode loadSpec(String fixture) throws IOException {
        return objectMapper.readTree(objectMapper.writeValueAsString(
                new org.yaml.snakeyaml.Yaml().load(Files.readString(repo("examples/projects/" + fixture)))));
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
            Path root = Files.createTempDirectory("forgex-api-sdk-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

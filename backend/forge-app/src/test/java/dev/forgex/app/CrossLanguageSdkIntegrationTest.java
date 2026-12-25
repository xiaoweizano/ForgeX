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
 * V3.4 cross-language SDK clients (ADR-048): the {@code api-sdk} provider renders TypeScript,
 * Python and Go clients from the same resolved scaffolding model as the OpenAPI contract, and all
 * clients cover the same tables, endpoints and fields.
 */
@SpringBootTest
class CrossLanguageSdkIntegrationTest {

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
    void generatesTypescriptPythonAndGoClientsFromTheSameScaffoldingModel() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/crud-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/flyway");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/api-sdk");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-web-jpa-crud-sdk.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .contains(
                        "sdk/openapi.yaml",
                        "sdk/typescript/src/client.ts",
                        "sdk/python/pyproject.toml",
                        "sdk/python/src/forgex_client.py",
                        "sdk/python/tests/test_forgex_client.py",
                        "sdk/python/README.md",
                        "sdk/go/go.mod",
                        "sdk/go/client.go",
                        "sdk/go/client_test.go",
                        "sdk/go/README.md",
                        "sdk/csharp/Client.csproj",
                        "sdk/csharp/ForgeXClient.cs",
                        "sdk/csharp/ClientCheck/ClientCheck.csproj",
                        "sdk/csharp/ClientCheck/Program.cs",
                        "sdk/csharp/README.md");

        String openapi = text(files.get("sdk/openapi.yaml"));
        String typescript = text(files.get("sdk/typescript/src/client.ts"));
        String python = text(files.get("sdk/python/src/forgex_client.py"));
        String go = text(files.get("sdk/go/client.go")).replaceAll("\\s+", " ");
        String csharp = text(files.get("sdk/csharp/ForgeXClient.cs")).replaceAll("\\s+", " ");

        // Cross-language contract: every client covers the same endpoints for both tables.
        for (String endpoint : new String[] {"/api/products", "/api/categorys"}) {
            assertThat(openapi).as("openapi %s", endpoint).contains(endpoint + ":");
            assertThat(typescript).as("typescript %s", endpoint).contains("'" + endpoint + "'");
            assertThat(python).as("python %s", endpoint).contains("\"" + endpoint + "\"");
            assertThat(go).as("go %s", endpoint).contains("\"" + endpoint + "\"");
            assertThat(csharp).as("csharp %s", endpoint).contains("\"" + endpoint + "\"");
        }
        // ... and the same entity fields.
        assertThat(typescript).contains("name: string", "price: number", "createdAt?: string | null");
        assertThat(python).contains("name: str", "price: float", "createdAt: str | None = None");
        assertThat(go)
                .contains("Name string `json:\"name\"`")
                .contains("Price float64 `json:\"price\"`")
                .contains("CreatedAt *string `json:\"createdAt\"`");
        assertThat(csharp)
                .contains("public string Name { get; set; } = string.Empty;")
                .contains("public decimal Price { get; set; }")
                .contains("public string? CreatedAt { get; set; }");

        // Python client details.
        assertThat(python)
                .contains("class ApiError(Exception):")
                .contains("def default_transport")
                .contains("class ForgeXClient:")
                .contains("def list_product(self) -> list[Product]:")
                .contains("def get_product(self, id: int) -> Product:")
                .contains("def create_product(")
                .contains("def update_product(")
                .contains("def delete_category(self, id: int) -> None:");
        assertThat(text(files.get("sdk/python/tests/test_forgex_client.py")))
                .contains("def test_lists_and_deletes_with_stub_transport()")
                .contains("def test_raises_api_error_for_non_success_status()")
                .contains("pytest.raises(ApiError)");
        assertThat(text(files.get("sdk/python/pyproject.toml")))
                .contains("name = \"crud-service-sdk\"")
                .contains("pytest==8.3.4");
        assertThat(text(files.get("sdk/python/README.md")))
                .contains("Python SDK")
                .contains("list_product()");

        // Go client details.
        assertThat(go)
                .contains("package sdk")
                .contains("type Product struct {")
                .contains("Id int `json:\"id\"`")
                .contains("type Client struct")
                .contains("func NewClient(baseURL string) *Client")
                .contains("type APIError struct")
                .contains("func (c *Client) ListProduct(ctx context.Context) ([]Product, error)")
                .contains("func (c *Client) GetProduct(ctx context.Context, id int) (*Product, error)")
                .contains("func (c *Client) CreateProduct(ctx context.Context, entity Product) (*Product, error)")
                .contains(
                        "func (c *Client) UpdateProduct(ctx context.Context, id int, entity Product) (*Product, error)")
                .contains("func (c *Client) DeleteCategory(ctx context.Context, id int) error");
        assertThat(text(files.get("sdk/go/client_test.go")).replaceAll("\\s+", " "))
                .contains("func TestClientCRUDRequests(t *testing.T)")
                .contains("func TestClientReturnsAPIError(t *testing.T)");
        assertThat(text(files.get("sdk/go/go.mod"))).contains("module example.com/crud-service-sdk");
        assertThat(text(files.get("sdk/go/README.md"))).contains("Go SDK").contains("ListProduct");

        // C# client details.
        assertThat(csharp)
                .contains("namespace ForgeX.Sdk;")
                .contains("public sealed class ApiError : Exception")
                .contains("public sealed class Product")
                .contains("public sealed class ForgeXClient")
                .contains("ListProductAsync(")
                .contains("GetProductAsync( long id, CancellationToken cancellationToken = default)")
                .contains("CreateProductAsync( Product entity, CancellationToken cancellationToken = default)")
                .contains("UpdateProductAsync( long id, Product entity, CancellationToken cancellationToken = default)")
                .contains("DeleteCategoryAsync( long id, CancellationToken cancellationToken = default)");
        assertThat(text(files.get("sdk/csharp/Client.csproj")))
                .contains("<TargetFramework>net10.0</TargetFramework>")
                .contains("<Compile Include=\"ForgeXClient.cs\" />");
        assertThat(text(files.get("sdk/csharp/ClientCheck/ClientCheck.csproj")))
                .contains("<OutputType>Exe</OutputType>")
                .contains("<ProjectReference Include=\"../Client.csproj\" />");
        assertThat(text(files.get("sdk/csharp/ClientCheck/Program.cs")).replaceAll("\\s+", " "))
                .contains("DELETE /api/products/0")
                .contains("await failingApi.ListProductAsync();")
                .contains("SDK check passed");
        assertThat(text(files.get("sdk/csharp/README.md"))).contains(".NET SDK").contains("ListProductAsync");

        assertThat(text(files.get("README.md")))
                .contains("## API contract and client SDKs")
                .contains("sdk/python/")
                .contains("sdk/go/")
                .contains("sdk/csharp/");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-cross-sdk-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Cross-language SDK project ZIP written to " + zipOut);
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
            Path root = Files.createTempDirectory("forgex-cross-sdk-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

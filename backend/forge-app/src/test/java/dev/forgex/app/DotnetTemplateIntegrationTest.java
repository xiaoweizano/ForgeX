package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * .NET 10 project family (V3.0 target, ADR-044): the built-in {@code dotnet-web-api} template
 * resolves against the catalog's dotnet family and generates an ASP.NET Core minimal Web API
 * project (net10.0 csproj, Program.cs endpoints, README, .gitignore) deterministically.
 */
@SpringBootTest
class DotnetTemplateIntegrationTest {

    private static final String SPEC_YAML = """
        schemaVersion: "1"
        project:
          groupId: com.acme
          artifactId: dotnet-service
          name: Dotnet Service
          description: ASP.NET Core minimal API service built with the .NET SDK.
          packageName: com.acme.dotnetservice
          version: 0.1.0
          javaVersion: "21"
        template:
          id: org.forgex.template.dotnet-web-api
          versionRange: 1.0.0
        build:
          system: dotnet
          toolVersion: "10.x"
        capabilities: []
        output:
          fileName: dotnet-service
        """;

    private static final Path TEST_ROOT = createTestRoot();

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
    void generatesADeterministicDotnetMinimalApiProject() throws Exception {
        JsonNode spec =
                objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml().load(SPEC_YAML)));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);

        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("valid");
        assertThat(outcome.diagnostics())
                .extracting(dev.forgex.core.resolver.PlanDiagnostic::code)
                .doesNotContain("COMPATIBILITY_UNVERIFIED", "DOTNET_UNSUPPORTED");
        assertThat(outcome.plan()).isNotNull();

        JsonNode build = outcome.plan().path("build");
        assertThat(build.path("system").asText()).isEqualTo("dotnet");
        assertThat(build.path("command")).extracting(JsonNode::asText).containsExactly("dotnet", "build", "--nologo");

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet())
                .containsExactlyInAnyOrder("dotnet-service.csproj", "Program.cs", "README.md", ".gitignore");

        assertThat(text(files.get("dotnet-service.csproj")))
                .contains("<Project Sdk=\"Microsoft.NET.Sdk.Web\">")
                .contains("<TargetFramework>net10.0</TargetFramework>")
                .contains("<Nullable>enable</Nullable>")
                .contains("<RootNamespace>com.acme.dotnetservice</RootNamespace>")
                .contains("<AssemblyName>dotnet-service</AssemblyName>");
        assertThat(text(files.get("Program.cs")))
                .contains("app.MapGet(\"/health\"")
                .contains("new Health(\"ok\", \"dotnet-service\")")
                .contains("app.MapGet(\"/greet\"")
                .contains("\"Hello, stranger\"")
                .contains("public sealed record Greeting(string Message);");
        assertThat(text(files.get("README.md")))
                .contains("ASP.NET Core minimal Web API")
                .contains("dotnet build --nologo")
                .contains("GET /greet");
        assertThat(text(files.get(".gitignore"))).contains("bin/").contains("obj/");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());

        Path zipOut = Paths.get("target", "generated-dotnet-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println(".NET project ZIP written to " + zipOut);
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-dotnet-template-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}

package dev.forgex.core.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.Json;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** V3.0 catalog-driven build verification: per-family buildVerification blocks (ADR-044). */
class CatalogParsersCompatibilityTest {

    @Test
    void bundledCatalogDeclaresBuildVerificationPerFamily() {
        CompatibilityCatalog catalog = parseResource();

        assertThat(catalog.projectFamily("spring-boot-web").orElseThrow().buildCommand())
                .contains(java.util.List.of("mvn", "-B", "verify"));
        assertThat(catalog.projectFamily("spring-boot-web-gradle").orElseThrow().buildCommand())
                .contains(java.util.List.of("gradle", "build"));
        assertThat(catalog.projectFamily("spring-boot-web-gradle").orElseThrow().buildSystem())
                .isEqualTo("gradle");
    }

    @Test
    void bundledCatalogExposesPlatformPinsKeyedByBuildSystem() {
        CompatibilityCatalog catalog = parseResource();

        assertThat(catalog.buildSystemPin("maven").orElseThrow().supported()).containsExactly("3.9.x");
        assertThat(catalog.buildSystemPin("maven").orElseThrow().tested()).containsExactly("3.9.16");
        assertThat(catalog.buildSystemPin("gradle").orElseThrow().supported()).containsExactly("8.14.x");
        assertThat(catalog.buildSystemPin("gradle").orElseThrow().tested()).containsExactly("8.14.2");
        assertThat(catalog.buildSystemPin("npm").orElseThrow().supported()).containsExactly("22.x");
        assertThat(catalog.buildSystemPin("pip").orElseThrow().tested()).contains("3.12.13");
        assertThat(catalog.buildSystemPin("go").orElseThrow().tested()).contains("1.27.5");
        assertThat(catalog.buildSystemPin("dotnet").orElseThrow().supported()).containsExactly("10.x");
        assertThat(catalog.buildSystemPin("dotnet").orElseThrow().tested()).containsExactly("10.0.405");
        assertThat(catalog.buildSystemPin("unknown")).isEmpty();
        // Legacy fields stay populated for resolver code.
        assertThat(catalog.mavenSupported()).containsExactly("3.9.x");
        assertThat(catalog.nodeTested()).contains("22.14.0");
    }

    @Test
    void javaFamiliesDeclareTheScaffoldingTypeMapping() {
        CompatibilityCatalog catalog = parseResource();

        var javaTypes =
                catalog.projectFamily("spring-boot-web-jpa").orElseThrow().scaffoldingTypes();
        assertThat(javaTypes).isNotNull();
        assertThat(javaTypes.language()).isEqualTo("java");
        assertThat(javaTypes.types())
                .containsEntry("string", "String")
                .containsEntry("decimal", "java.math.BigDecimal");
        assertThat(javaTypes.sqlTypes()).containsEntry("string", "VARCHAR({length})");
        // V3.2: the Node/TypeScript family declares its own language mapping for non-Java scaffolders.
        var tsTypes = catalog.projectFamily("node-ts-service").orElseThrow().scaffoldingTypes();
        assertThat(tsTypes).isNotNull();
        assertThat(tsTypes.language()).isEqualTo("typescript");
        assertThat(tsTypes.types())
                .containsEntry("string", "string")
                .containsEntry("long", "number")
                .containsEntry("boolean", "boolean")
                .containsEntry("timestamp", "string");
        assertThat(tsTypes.sqlTypes()).containsEntry("string", "VARCHAR({length})");
        // V3.2: the Python family declares its own mapping for the Python CRUD scaffolder.
        var pyTypes =
                catalog.projectFamily("python-pytest-service").orElseThrow().scaffoldingTypes();
        assertThat(pyTypes).isNotNull();
        assertThat(pyTypes.language()).isEqualTo("python");
        assertThat(pyTypes.types())
                .containsEntry("string", "str")
                .containsEntry("long", "int")
                .containsEntry("decimal", "float")
                .containsEntry("boolean", "bool");
        assertThat(pyTypes.sqlTypes()).containsEntry("string", "VARCHAR({length})");
        // V3.4: the Go family declares its own mapping for the Go CRUD scaffolder.
        var goTypes = catalog.projectFamily("go-http-service").orElseThrow().scaffoldingTypes();
        assertThat(goTypes).isNotNull();
        assertThat(goTypes.language()).isEqualTo("go");
        assertThat(goTypes.types())
                .containsEntry("string", "string")
                .containsEntry("long", "int")
                .containsEntry("decimal", "float64")
                .containsEntry("boolean", "bool");
        assertThat(goTypes.sqlTypes()).containsEntry("string", "VARCHAR({length})");
        // V3.4: the .NET family declares its own C# mapping for the .NET CRUD scaffolder.
        var csTypes = catalog.projectFamily("dotnet-web-api").orElseThrow().scaffoldingTypes();
        assertThat(csTypes).isNotNull();
        assertThat(csTypes.language()).isEqualTo("csharp");
        assertThat(csTypes.types())
                .containsEntry("string", "string")
                .containsEntry("long", "long")
                .containsEntry("decimal", "decimal")
                .containsEntry("uuid", "Guid")
                .containsEntry("timestamp", "DateTime");
        assertThat(csTypes.sqlTypes()).containsEntry("string", "VARCHAR({length})");
        // Families without a scaffolder still declare no mapping.
        assertThat(catalog.projectFamily("kotlin-gradle-service").orElseThrow().scaffoldingTypes())
                .isNull();
    }

    @Test
    void familiesWithoutBuildVerificationKeepTheLegacyDefault() {
        JsonNode root = Json.parseYaml("""
                catalogVersion: "t"
                platform: {forgeXVersion: "t", java: {required: "21"}}
                artifacts: []
                projectFamilies:
                  - id: family-x
                    template: {id: org.example.tpl, version: 1.0.0}
                    buildSystem: maven
                    status: declared
                """);

        CompatibilityCatalog catalog = CatalogParsers.parseCompatibility(root);

        assertThat(catalog.projectFamily("family-x").orElseThrow().buildCommand())
                .isEmpty();
    }

    private static CompatibilityCatalog parseResource() {
        try (var stream =
                CompatibilityCatalog.class.getClassLoader().getResourceAsStream("catalog/compatibility.yaml")) {
            String yaml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return CatalogParsers.parseCompatibility(Json.parseYaml(yaml));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not read catalog/compatibility.yaml", e);
        }
    }
}

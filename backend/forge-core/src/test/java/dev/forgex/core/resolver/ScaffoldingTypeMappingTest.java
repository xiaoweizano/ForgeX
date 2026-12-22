package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * V3.2 (ADR-046) golden proof: the scaffolding type mapping moved from resolver code into the
 * project family's catalog data, and the frozen plan columns stay byte-for-byte what the legacy
 * Java mapping produced — both when the family declares the table and when it falls back to the
 * legacy default.
 */
class ScaffoldingTypeMappingTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-22T00:00:00Z"), ZoneOffset.UTC);

    private static final String TEMPLATE_MANIFEST = """
            {"id":"org.forgex.template.spring-boot-web","version":"1.0.0","name":"Spring Boot Web",
             "description":"Web template.","license":"Apache-2.0","projectKind":"spring-boot-web",
             "buildSystems":["maven"],"providesCapabilities":[],"requiredCapabilities":[],
             "optionalCapabilities":[],"parametersSchema":"schemas/parameters.schema.json",
             "files":[{"source":"files/pom.xml.ftl","target":"pom.xml","strategy":"create"}],
             "slots":[{"id":"documentation","kind":"documentation","target":"README.md","merge":"append-block"}],
             "compatibility":{"java":["21"],"buildTools":[{"id":"maven","versions":["3.9.x"]}]},
             "minimumForgeXVersion":"0.1.0"}
            """;

    @Test
    void javaFamilyDataReproducesTheLegacyMappingExactly() {
        Resolver resolver = resolver(new TestRepositories());

        ResolutionOutcome outcome = resolver.resolve(specWithScaffolding(), false);

        assertThat(outcome.isBlocked()).isFalse();
        var columns = outcome.plan().path("scaffolding").path(0).path("columns");
        // The exact legacy outputs for every logical type, including the length rules.
        assertThat(columnType(columns, "id")).isEqualTo("java.util.UUID|VARCHAR(36)");
        assertThat(columnType(columns, "name")).isEqualTo("String|VARCHAR(64)");
        assertThat(columnType(columns, "summary")).isEqualTo("String|VARCHAR(255)");
        assertThat(columnType(columns, "views")).isEqualTo("Integer|INTEGER");
        assertThat(columnType(columns, "big_count")).isEqualTo("Long|BIGINT");
        assertThat(columnType(columns, "price")).isEqualTo("java.math.BigDecimal|DECIMAL(19,4)");
        assertThat(columnType(columns, "active")).isEqualTo("Boolean|BOOLEAN");
        assertThat(columnType(columns, "born_on")).isEqualTo("java.time.LocalDate|DATE");
        assertThat(columnType(columns, "created_at")).isEqualTo("java.time.LocalDateTime|TIMESTAMP");
        // Unknown logical types fall back to the string mapping, as before.
        assertThat(columnType(columns, "mystery")).isEqualTo("String|VARCHAR(255)");
    }

    @Test
    void familiesWithoutTheBlockFallBackToTheLegacyDefault() {
        TestRepositories repositories = new TestRepositories();
        // A catalog whose only family declares no scaffoldingTypes block (old catalog shape).
        CompatibilityCatalogRepository legacyCatalog = new CompatibilityCatalogRepository() {
            @Override
            public Optional<StoredCatalog> findActive() {
                String yaml = """
                        catalogVersion: "2026.12.3"
                        platform: {forgeXVersion: "2.6.0", java: {required: "21"}}
                        artifacts: []
                        projectFamilies:
                          - id: spring-boot-web
                            template: {id: org.forgex.template.spring-boot-web, version: 1.0.0}
                            buildSystem: maven
                            javaVersion: "21"
                            springBootVersion: 3.5.16
                            status: declared
                        """;
                var parsed = Json.parseYaml(yaml);
                return Optional.of(new StoredCatalog(
                        CatalogParsers.catalogVersion(parsed),
                        Json.toJson(CatalogParsers.parseCompatibility(parsed)),
                        "a".repeat(64),
                        true));
            }

            @Override
            public Optional<StoredCatalog> findByVersion(String version) {
                return findActive();
            }

            @Override
            public boolean publish(String version, String contentJson, String sha256, long insertedAtEpochMillis) {
                return false;
            }
        };
        Resolver resolver = new Resolver(
                repositories.templateRepository(),
                repositories.providerRepository(),
                capabilities(),
                legacyCatalog,
                () -> "ID",
                CLOCK,
                "0.1.0-SNAPSHOT");
        repositories.installTemplate(TestRepositories.templateRecord(TEMPLATE_MANIFEST));

        ResolutionOutcome outcome = resolver.resolve(specWithScaffolding(), false);

        assertThat(outcome.isBlocked()).isFalse();
        var columns = outcome.plan().path("scaffolding").path(0).path("columns");
        assertThat(columnType(columns, "name")).isEqualTo("String|VARCHAR(64)");
        assertThat(columnType(columns, "price")).isEqualTo("java.math.BigDecimal|DECIMAL(19,4)");
        assertThat(columnType(columns, "mystery")).isEqualTo("String|VARCHAR(255)");
    }

    private static Resolver resolver(TestRepositories repositories) {
        repositories.installTemplate(TestRepositories.templateRecord(TEMPLATE_MANIFEST));
        return new Resolver(
                repositories.templateRepository(),
                repositories.providerRepository(),
                capabilities(),
                repositories.compatibilityRepository(),
                () -> "ID",
                CLOCK,
                "0.1.0-SNAPSHOT");
    }

    private static String columnType(com.fasterxml.jackson.databind.JsonNode columns, String name) {
        for (var column : columns) {
            if (name.equals(column.path("name").asText())) {
                return column.path("javaType").asText() + "|"
                        + column.path("sqlType").asText();
            }
        }
        throw new AssertionError("missing column " + name);
    }

    private static ProjectSpec specWithScaffolding() {
        List<ProjectSpec.ScaffoldColumn> columns = List.of(
                new ProjectSpec.ScaffoldColumn("id", "uuid", false, true, null),
                new ProjectSpec.ScaffoldColumn("name", "string", false, false, 64),
                new ProjectSpec.ScaffoldColumn("summary", "string", true, false, null),
                new ProjectSpec.ScaffoldColumn("views", "int", false, false, null),
                new ProjectSpec.ScaffoldColumn("big_count", "long", false, false, null),
                new ProjectSpec.ScaffoldColumn("price", "decimal", false, false, null),
                new ProjectSpec.ScaffoldColumn("active", "boolean", false, false, null),
                new ProjectSpec.ScaffoldColumn("born_on", "date", true, false, null),
                new ProjectSpec.ScaffoldColumn("created_at", "timestamp", false, false, null),
                new ProjectSpec.ScaffoldColumn("mystery", "unknownType", true, false, null));
        return new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "catalog",
                "Catalog App",
                null,
                "com.acme.catalog",
                "0.1.0",
                "21",
                "maven",
                null,
                List.of(),
                Json.mapper().createObjectNode(),
                List.of(new ProjectSpec.ScaffoldTable("product_category", columns)),
                null,
                true,
                List.of());
    }

    private static CapabilityDefinitionRepository capabilities() {
        byte[] content;
        try (var stream =
                ScaffoldingTypeMappingTest.class.getClassLoader().getResourceAsStream("catalog/capabilities.yaml")) {
            content = stream == null ? new byte[0] : stream.readAllBytes();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        var root = CatalogParsers.parseYaml(content);
        List<dev.forgex.core.catalog.CapabilityDefinition> definitions =
                CatalogParsers.parseCapabilities(root, CatalogParsers.catalogVersion(root));
        return new CapabilityDefinitionRepository() {
            @Override
            public boolean insertIfAbsent(dev.forgex.core.catalog.CapabilityDefinition definition) {
                return false;
            }

            @Override
            public List<dev.forgex.core.catalog.CapabilityDefinition> findAll() {
                return definitions;
            }

            @Override
            public Optional<dev.forgex.core.catalog.CapabilityDefinition> findById(String id) {
                return definitions.stream().filter(d -> d.id().equals(id)).findFirst();
            }
        };
    }
}

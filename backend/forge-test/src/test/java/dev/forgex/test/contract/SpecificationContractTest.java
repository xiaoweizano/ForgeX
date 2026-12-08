package dev.forgex.test.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Validates frozen schemas, catalogs, example packages and the OpenAPI draft. */
class SpecificationContractTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonSchemaFactory SCHEMAS = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);

    private static Path repoRoot;

    @BeforeAll
    static void resolveRepoRoot() {
        String configured = System.getProperty("forgex.repo.root");
        assertThat(configured)
                .as("forgex.repo.root must be set by Maven Surefire")
                .isNotBlank();
        repoRoot = Path.of(configured).toAbsolutePath().normalize();
        assertThat(repoRoot.resolve("schemas")).isDirectory();
    }

    @Test
    void allSchemasCompile() {
        for (String schema : List.of(
                "schemas/manifest/provider-manifest.schema.json",
                "schemas/manifest/template-manifest.schema.json",
                "schemas/catalog/capability-catalog.schema.json",
                "schemas/catalog/compatibility-catalog.schema.json",
                "schemas/generation/project-spec.schema.json",
                "schemas/generation/generation-plan.schema.json")) {
            JsonSchema compiled = SCHEMAS.getSchema(json(schema));
            assertThat(compiled).as(schema).isNotNull();
        }
    }

    @Test
    void catalogsAndExamplesMatchTheirSchemas() {
        assertValid("schemas/catalog/capability-catalog.schema.json", yaml("catalog/capabilities.yaml"));
        assertValid("schemas/catalog/compatibility-catalog.schema.json", yaml("catalog/compatibility.yaml"));
        assertValid(
                "schemas/manifest/provider-manifest.schema.json",
                yaml("examples/packages/providers/sa-token/provider.yaml"));
        assertValid(
                "schemas/manifest/template-manifest.schema.json",
                yaml("examples/packages/templates/spring-boot-web/template.yaml"));
        assertValid(
                "schemas/generation/project-spec.schema.json", yaml("examples/projects/spring-boot-web-sa-token.yaml"));

        for (String fixture : List.of(
                "examples/conflicts/dual-primary-authentication.yaml",
                "examples/conflicts/data-scope-without-mybatis-plus.yaml")) {
            assertValid(
                    "schemas/generation/project-spec.schema.json", yaml(fixture).get("projectSpec"));
        }

        assertValid(
                "schemas/manifest/provider-manifest.schema.json",
                yaml("examples/packages/providers/sa-token-full/provider.yaml"));
        assertValid(
                "schemas/manifest/template-manifest.schema.json",
                yaml("examples/packages/templates/spring-boot-jpa/template.yaml"));
        assertValid(
                "schemas/generation/project-spec.schema.json", yaml("examples/projects/spring-boot-jpa-sa-token.yaml"));
    }

    @Test
    void examplePackagesAreInternallyConsistent() {
        JsonNode capabilities = yaml("catalog/capabilities.yaml");
        JsonNode compatibility = yaml("catalog/compatibility.yaml");
        JsonNode provider = yaml("examples/packages/providers/sa-token/provider.yaml");
        JsonNode template = yaml("examples/packages/templates/spring-boot-web/template.yaml");

        Set<String> catalogKeys = new TreeSet<>();
        int artifactCount = 0;
        for (JsonNode artifact : compatibility.get("artifacts")) {
            artifactCount++;
            catalogKeys.add(artifact.get("key").asText());
        }
        // A TreeSet silently collapses duplicates, so compare counts as well.
        assertThat(catalogKeys).as("catalog artifact keys must be unique").hasSize(artifactCount);

        for (JsonNode dependency : concat(provider.path("dependencies"), template.path("dependencies"))) {
            if (dependency.has("versionRef")) {
                assertThat(catalogKeys).contains(dependency.get("versionRef").asText());
            }
        }

        Set<String> capabilityIds = new TreeSet<>();
        capabilities
                .get("capabilities")
                .forEach(c -> capabilityIds.add(c.get("id").asText()));
        assertThat(capabilityIds).doesNotHaveDuplicates();
        provider.get("capabilities")
                .forEach(c -> assertThat(capabilityIds).contains(c.get("id").asText()));
        provider.get("requires")
                .forEach(r ->
                        assertThat(capabilityIds).contains(r.get("capability").asText()));
        template.path("providesCapabilities")
                .forEach(c -> assertThat(capabilityIds).contains(c.asText()));
        template.path("optionalCapabilities")
                .forEach(c -> assertThat(capabilityIds).contains(c.asText()));

        Map<String, JsonNode> slots = new HashMap<>();
        template.get("slots").forEach(slot -> slots.put(slot.get("id").asText(), slot));
        assertThat(slots).hasSize(template.get("slots").size());
        provider.path("generation")
                .path("requiresSlots")
                .forEach(slot -> assertThat(slots).containsKey(slot.asText()));

        String templateRoot = provider.path("generation").path("templateRoot").asText();
        for (JsonNode contribution : provider.path("generation").path("contributions")) {
            String slotId = contribution.get("slot").asText();
            assertThat(slots).containsKey(slotId);
            String source = contribution.get("source").asText();
            assertThat(source).startsWith(templateRoot + "/");
            assertThat(repo("examples/packages/providers/sa-token").resolve(source))
                    .isRegularFile();
            JsonNode slot = slots.get(slotId);
            if ("files".equals(slot.get("kind").asText())) {
                assertThat(contribution.has("target")).as("file slot target").isTrue();
            } else {
                assertThat(contribution.has("target"))
                        .as("template-targeted slot")
                        .isFalse();
            }
        }

        Set<String> templateTargets = new TreeSet<>();
        for (JsonNode file : template.get("files")) {
            String source = file.get("source").asText();
            assertThat(repo("examples/packages/templates/spring-boot-web").resolve(source))
                    .isRegularFile();
            assertThat(templateTargets.add(file.get("target").asText())).isTrue();
        }

        assertThat(repo("examples/packages/providers/sa-token")
                        .resolve(provider.get("configurationSchema").asText()))
                .isRegularFile();
        assertThat(repo("examples/packages/templates/spring-boot-web")
                        .resolve(template.get("parametersSchema").asText()))
                .isRegularFile();
    }

    @Test
    void fixtureParametersAndProviderConfigurationMatchTheirSchemas() {
        JsonNode template = yaml("examples/packages/templates/spring-boot-web/template.yaml");
        JsonNode fixture = yaml("examples/packages/templates/spring-boot-web/tests/fixture-parameters.yaml");
        JsonSchema parametersSchema = jsonSchema("examples/packages/templates/spring-boot-web/"
                + template.get("parametersSchema").asText());
        assertThat(parametersSchema.validate(fixture.get("parameters"))).isEmpty();

        JsonNode provider = yaml("examples/packages/providers/sa-token/provider.yaml");
        JsonNode expected = yaml("examples/packages/providers/sa-token/tests/expected-files.yaml");
        JsonSchema configurationSchema = jsonSchema("examples/packages/providers/sa-token/"
                + provider.get("configurationSchema").asText());
        assertThat(configurationSchema.validate(expected.get("config"))).isEmpty();

        JsonNode project = yaml("examples/projects/spring-boot-web-sa-token.yaml");
        assertThat(configurationSchema.validate(
                        project.get("capabilities").get(0).get("configuration")))
                .isEmpty();
    }

    @Test
    void unknownManifestFieldsAndUnsafePathsFailClosed() {
        JsonNode provider = yaml("examples/packages/providers/sa-token/provider.yaml");
        JsonNode schema = json("schemas/manifest/provider-manifest.schema.json");

        JsonNode withUnknown = provider.deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) withUnknown).put("trust", "OFFICIAL");
        assertThat(SCHEMAS.getSchema(schema).validate(withUnknown)).isNotEmpty();

        JsonNode withTraversal = provider.deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode)
                        withTraversal.path("generation").path("contributions").get(0))
                .put("target", "../escape.java");
        assertThat(SCHEMAS.getSchema(schema).validate(withTraversal)).isNotEmpty();

        JsonNode template = yaml("examples/packages/templates/spring-boot-web/template.yaml");
        JsonNode templateSchema = json("schemas/manifest/template-manifest.schema.json");
        JsonNode replaceBase = template.deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode)
                        replaceBase.path("files").get(0))
                .put("strategy", "replace");
        assertThat(SCHEMAS.getSchema(templateSchema).validate(replaceBase)).isNotEmpty();
    }

    @Test
    void compatibilityPinsMatchApplicationConfiguration() {
        JsonNode catalog = yaml("catalog/compatibility.yaml");
        JsonNode app = yaml("backend/forge-app/src/main/resources/application.yml");

        assertThat(catalog.path("platform").path("manifestSchemaVersion").asText())
                .isEqualTo("1");
        assertThat(catalog.path("platform").path("java").path("required").asText())
                .isEqualTo("21");
        assertThat(catalog.path("platform")
                        .path("build")
                        .path("maven")
                        .path("tested")
                        .get(0)
                        .asText())
                .isEqualTo("3.9.16");
        assertThat(catalog.path("platform").path("node").path("tested").get(0).asText())
                .isEqualTo("22.14.0");
        JsonNode springBootParent = null;
        for (JsonNode artifact : catalog.path("artifacts")) {
            if ("spring-boot-starter-parent".equals(artifact.path("artifactId").asText())) {
                springBootParent = artifact;
            }
        }
        assertThat(springBootParent).as("spring-boot-starter-parent artifact").isNotNull();
        assertThat(springBootParent.path("version").asText()).isEqualTo("3.5.16");

        assertThat(app.path("forgex")
                        .path("platform")
                        .path("manifest-schema-version")
                        .asText())
                .isEqualTo(
                        catalog.path("platform").path("manifestSchemaVersion").asText());
        assertThat(app.path("forgex").path("platform").path("catalog-version").asText())
                .isEqualTo(catalog.path("catalogVersion").asText());
    }

    @Test
    void openApiDraftIsParsableAndReferencesCanonicalSchemas() throws IOException {
        Path openApiPath = repoRoot.resolve("specs/openapi/forgex-v1.yaml");
        JsonNode openApi = YAML.readTree(openApiPath.toFile());

        assertThat(openApi.path("openapi").asText()).isEqualTo("3.1.0");
        assertThat(openApi.path("info").path("title").asText()).isEqualTo("ForgeX API");
        assertThat(openApi.path("paths").has("/api/v1/system/health")).isTrue();
        assertThat(openApi.path("paths").has("/api/v1/generations/resolve")).isTrue();
        assertThat(openApi.path("paths").has("/api/v1/packages/{packageType}/{packageId}/enable"))
                .isTrue();
        assertThat(openApi.path("components").path("securitySchemes").has("bearerAuth"))
                .isTrue();

        Set<String> externalRefs = new TreeSet<>();
        collectRefs(openApi, externalRefs);
        assertThat(externalRefs).isNotEmpty();
        for (String ref : externalRefs) {
            String filePart = ref.split("#", 2)[0];
            assertThat(openApiPath.getParent().resolve(filePart).normalize())
                    .as("OpenAPI external ref %s", ref)
                    .isRegularFile();
        }
    }

    private static void collectRefs(JsonNode node, Set<String> refs) {
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if ("$ref".equals(field.getKey())
                        && field.getValue().isTextual()
                        && !field.getValue().asText().startsWith("#")) {
                    refs.add(field.getValue().asText());
                }
                collectRefs(field.getValue(), refs);
            }
        } else if (node.isArray()) {
            node.forEach(child -> collectRefs(child, refs));
        }
    }

    private static List<JsonNode> concat(JsonNode first, JsonNode second) {
        List<JsonNode> nodes = new ArrayList<>();
        first.forEach(nodes::add);
        second.forEach(nodes::add);
        return nodes;
    }

    private static void assertValid(String schemaPath, JsonNode document) {
        JsonSchema schema = jsonSchema(schemaPath);
        Set<ValidationMessage> errors = schema.validate(document);
        assertThat(errors)
                .as(
                        "%s must validate against %s: %s",
                        schemaPath,
                        schemaPath,
                        errors.stream().map(ValidationMessage::getMessage).toList())
                .isEmpty();
    }

    private static JsonSchema jsonSchema(String packageRelativePath) {
        return SCHEMAS.getSchema(json(packageRelativePath));
    }

    private static JsonNode yaml(String repositoryRelativePath) {
        try {
            return YAML.readTree(repo(repositoryRelativePath).toFile());
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + repositoryRelativePath, e);
        }
    }

    private static JsonNode json(String repositoryRelativePath) {
        try {
            return JSON.readTree(repo(repositoryRelativePath).toFile());
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + repositoryRelativePath, e);
        }
    }

    private static Path repo(String repositoryRelativePath) {
        return repoRoot.resolve(repositoryRelativePath);
    }
}

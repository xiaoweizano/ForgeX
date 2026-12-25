package dev.forgex.core.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.Json;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Parses the official {@code catalog/*.yaml} files into immutable catalog models. */
public final class CatalogParsers {

    private CatalogParsers() {}

    public static String catalogVersion(JsonNode catalogRoot) {
        return catalogRoot.path("catalogVersion").asText();
    }

    public static List<CapabilityDefinition> parseCapabilities(JsonNode root, String catalogVersion) {
        List<CapabilityDefinition> definitions = new ArrayList<>();
        for (JsonNode node : root.path("capabilities")) {
            definitions.add(new CapabilityDefinition(
                    node.path("id").asText(),
                    node.path("name").asText(),
                    node.path("description").asText(),
                    node.path("domain").asText(),
                    node.path("status").asText("active"),
                    node.path("satisfaction").asText("provider-only"),
                    node.path("selection").path("singlePrimary").asBoolean(false),
                    node.path("selection").path("allowSupporting").asBoolean(false),
                    stringList(node.path("standardFeatures")),
                    stringList(node.path("baselineFeatures")),
                    node.path("release").asText(),
                    catalogVersion));
        }
        return List.copyOf(definitions);
    }

    public static CompatibilityCatalog parseCompatibility(JsonNode root) {
        Map<String, CompatibilityCatalog.ArtifactPin> artifacts = new LinkedHashMap<>();
        for (JsonNode node : root.path("artifacts")) {
            var pin = new CompatibilityCatalog.ArtifactPin(
                    node.path("key").asText(),
                    node.path("groupId").asText(),
                    node.path("artifactId").asText(),
                    node.path("version").asText(),
                    node.path("kind").asText("dependency"),
                    node.path("usage").asText("generated-project"),
                    node.path("license").asText(""));
            artifacts.put(pin.key(), pin);
        }
        Map<String, CompatibilityCatalog.ProjectFamily> families = new LinkedHashMap<>();
        for (JsonNode node : root.path("projectFamilies")) {
            JsonNode buildVerification = node.path("buildVerification");
            CompatibilityCatalog.ScaffoldingTypes scaffoldingTypes = null;
            JsonNode scaffolding = node.path("scaffoldingTypes");
            if (scaffolding.isObject()) {
                Map<String, String> types = new LinkedHashMap<>();
                scaffolding
                        .path("types")
                        .fields()
                        .forEachRemaining(entry ->
                                types.put(entry.getKey(), entry.getValue().asText()));
                Map<String, String> sqlTypes = new LinkedHashMap<>();
                scaffolding
                        .path("sqlTypes")
                        .fields()
                        .forEachRemaining(entry ->
                                sqlTypes.put(entry.getKey(), entry.getValue().asText()));
                scaffoldingTypes = new CompatibilityCatalog.ScaffoldingTypes(
                        scaffolding.path("language").asText("java"), types, sqlTypes);
            }
            var family = new CompatibilityCatalog.ProjectFamily(
                    node.path("id").asText(),
                    node.path("template").path("id").asText(),
                    node.path("template").path("version").asText(),
                    node.path("buildSystem").asText("maven"),
                    node.hasNonNull("springBootVersion")
                            ? node.path("springBootVersion").asText()
                            : null,
                    node.path("status").asText("declared"),
                    buildVerification.hasNonNull("tool")
                            ? buildVerification.path("tool").asText()
                            : null,
                    stringList(buildVerification.path("args")),
                    scaffoldingTypes);
            families.put(family.id(), family);
        }
        Map<String, CompatibilityCatalog.BuildSystemPin> buildSystemPins = new LinkedHashMap<>();
        JsonNode platform = root.path("platform");
        putBuildSystemPin(buildSystemPins, "maven", platform.path("build").path("maven"));
        putBuildSystemPin(buildSystemPins, "gradle", platform.path("build").path("gradle"));
        putBuildSystemPin(buildSystemPins, "npm", platform.path("node"));
        putBuildSystemPin(buildSystemPins, "pip", platform.path("python"));
        putBuildSystemPin(buildSystemPins, "go", platform.path("go"));
        putBuildSystemPin(buildSystemPins, "dotnet", platform.path("dotnet"));
        return new CompatibilityCatalog(
                root.path("catalogVersion").asText(),
                root.path("updatedAt").asText(),
                root.path("platform").path("forgeXVersion").asText(),
                root.path("platform").path("manifestSchemaVersion").asText("1"),
                root.path("platform").path("java").path("required").asText("21"),
                stringList(root.path("platform").path("java").path("tested")),
                stringList(root.path("platform").path("build").path("maven").path("supported")),
                stringList(root.path("platform").path("build").path("maven").path("tested")),
                stringList(root.path("platform").path("node").path("tested")),
                artifacts,
                families,
                buildSystemPins);
    }

    private static void putBuildSystemPin(
            Map<String, CompatibilityCatalog.BuildSystemPin> pins, String buildSystem, JsonNode node) {
        List<String> supported = stringList(node.path("supported"));
        List<String> tested = stringList(node.path("tested"));
        if (!supported.isEmpty() || !tested.isEmpty()) {
            pins.put(buildSystem, new CompatibilityCatalog.BuildSystemPin(supported, tested));
        }
    }

    public static JsonNode parseYaml(byte[] content) {
        return Json.parseYaml(new String(content, java.nio.charset.StandardCharsets.UTF_8));
    }

    private static List<String> stringList(JsonNode arrayNode) {
        List<String> values = new ArrayList<>();
        if (arrayNode != null && arrayNode.isArray()) {
            arrayNode.forEach(item -> values.add(item.asText()));
        }
        return List.copyOf(values);
    }
}

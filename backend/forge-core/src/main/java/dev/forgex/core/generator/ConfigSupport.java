package dev.forgex.core.generator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import dev.forgex.core.packages.Json;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Validates template parameters / provider configuration against the package's bundled JSON Schema
 * and recursively applies schema defaults. Invalid values block generation.
 */
public final class ConfigSupport {

    private static final JsonSchemaFactory FACTORY = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);

    private ConfigSupport() {}

    public static JsonNode prepare(JsonNode schemaNode, JsonNode provided, String label) {
        JsonSchema schema;
        try {
            schema = FACTORY.getSchema(schemaNode);
        } catch (RuntimeException e) {
            throw GenerationException.blocked(
                    "CONFIG_SCHEMA_INVALID",
                    label + " schema is not a valid JSON Schema.",
                    "Fix the package's schema file.");
        }
        ObjectNode input = provided != null && provided.isObject()
                ? provided.deepCopy()
                : Json.mapper().createObjectNode();
        ObjectNode withDefaults = applyDefaults(input, schemaNode);
        Set<ValidationMessage> errors = schema.validate(withDefaults);
        if (!errors.isEmpty()) {
            List<String> messages = new ArrayList<>();
            errors.stream()
                    .limit(10)
                    .forEach(error -> messages.add(error.getInstanceLocation() + " " + error.getMessage()));
            throw new GenerationException(
                    GenerationException.Kind.BLOCKED,
                    List.of(dev.forgex.core.resolver.PlanDiagnostic.blocked(
                            "CONFIG_INVALID",
                            label + " is invalid: " + messages,
                            "Adjust the configuration to match the package schema.")));
        }
        return sorted(withDefaults);
    }

    private static ObjectNode applyDefaults(ObjectNode input, JsonNode schema) {
        ObjectNode result = input.deepCopy();
        JsonNode properties = schema.path("properties");
        if (!properties.isObject()) {
            return result;
        }
        properties.fields().forEachRemaining(entry -> {
            String name = entry.getKey();
            JsonNode propertySchema = entry.getValue();
            JsonNode existing = result.get(name);
            if (existing == null && propertySchema.has("default")) {
                result.set(name, propertySchema.get("default").deepCopy());
            }
            JsonNode present = result.get(name);
            if (present != null
                    && present.isObject()
                    && propertySchema.path("properties").isObject()) {
                result.set(name, applyDefaults((ObjectNode) present, propertySchema));
            }
        });
        return result;
    }

    private static ObjectNode sorted(ObjectNode node) {
        return SimpleModel.sortedCopy(node);
    }
}

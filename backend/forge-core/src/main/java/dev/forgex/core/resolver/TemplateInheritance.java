package dev.forgex.core.resolver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.packages.Json;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.SequencedSet;

/**
 * Limited, deterministic single-level template inheritance. A child template may declare
 * {@code extends: {id, versionRange}}; the effective manifest layers the child on top of the
 * parent:
 *
 * <ul>
 *   <li>{@code files}: the parent's files are the base; a child file with the same target
 *       replaces the parent file (deterministic override, no interleaving).
 *   <li>{@code dependencies}: merged by group/artifact id; a child entry wins on duplicate
 *       coordinates.
 *   <li>{@code slots}: same id — the child slot wins; parent-only slots stay available for
 *       provider contributions.
 *   <li>{@code providesCapabilities} and {@code optionalCapabilities}: union, child first.
 * </ul>
 *
 * <p>The parent must not extend another template: inheritance depth is exactly one, which keeps
 * the merge order explicit and the plan reproducible.
 */
public final class TemplateInheritance {

    private TemplateInheritance() {}

    /** Returns the child's declared parent reference, or null when the manifest has no extends. */
    public static ExtendsRef declaredParent(JsonNode childManifest) {
        JsonNode node = childManifest.path("extends");
        if (!node.isObject()) {
            return null;
        }
        String id = node.path("id").asText(null);
        String versionRange = node.path("versionRange").asText(null);
        if (id == null || id.isBlank() || versionRange == null || versionRange.isBlank()) {
            return null;
        }
        return new ExtendsRef(id, versionRange);
    }

    public record ExtendsRef(String id, String versionRange) {}

    /** Merges the parent manifest underneath the child manifest and returns the effective one. */
    public static JsonNode effectiveManifest(JsonNode childManifest, JsonNode parentManifest) {
        ObjectNode effective = childManifest.deepCopy();

        mergeArrayByTarget(effective, parentManifest, "files");
        mergeArrayByCoordinates(effective, parentManifest, "dependencies");
        mergeObjectById(effective, parentManifest, "slots");
        mergeArrayUnion(effective, parentManifest, "providesCapabilities");
        mergeArrayUnion(effective, parentManifest, "optionalCapabilities");
        return effective;
    }

    /** files: child targets win; parent-only targets are appended before the child's. */
    private static void mergeArrayByTarget(ObjectNode effective, JsonNode parentManifest, String field) {
        SequencedSet<String> childTargets = new LinkedHashSet<>();
        JsonNode childArray = effective.path(field);
        childArray.forEach(file -> childTargets.add(file.path("target").asText()));

        ArrayNode merged = Json.mapper().createArrayNode();
        JsonNode parentArray = parentManifest.path(field);
        parentArray.forEach(file -> {
            String target = file.path("target").asText();
            if (!childTargets.contains(target)) {
                merged.add(file.deepCopy());
            }
        });
        childArray.forEach(file -> merged.add(file.deepCopy()));
        effective.set(field, merged);
    }

    /** dependencies: merged by groupId/artifactId, child entries win on duplicates. */
    private static void mergeArrayByCoordinates(ObjectNode effective, JsonNode parentManifest, String field) {
        Map<String, JsonNode> byCoordinates = new LinkedHashMap<>();
        parentManifest.path(field).forEach(dep -> byCoordinates.put(coordinates(dep), dep.deepCopy()));
        effective.path(field).forEach(dep -> byCoordinates.put(coordinates(dep), dep.deepCopy()));
        ArrayNode merged = Json.mapper().createArrayNode();
        byCoordinates.values().forEach(merged::add);
        effective.set(field, merged);
    }

    private static String coordinates(JsonNode dependency) {
        return dependency.path("groupId").asText() + ":"
                + dependency.path("artifactId").asText();
    }

    /** slots and similar id-keyed object arrays: child entries win by id, parent-only kept. */
    private static void mergeObjectById(ObjectNode effective, JsonNode parentManifest, String field) {
        Map<String, JsonNode> byId = new LinkedHashMap<>();
        parentManifest.path(field).forEach(entry -> byId.put(entry.path("id").asText(), entry.deepCopy()));
        effective.path(field).forEach(entry -> byId.put(entry.path("id").asText(), entry.deepCopy()));
        ArrayNode merged = Json.mapper().createArrayNode();
        byId.values().forEach(merged::add);
        effective.set(field, merged);
    }

    /** Union of string arrays; child entries first, parent-only entries appended in parent order. */
    private static void mergeArrayUnion(ObjectNode effective, JsonNode parentManifest, String field) {
        SequencedSet<String> values = new LinkedHashSet<>();
        effective.path(field).forEach(item -> values.add(item.asText()));
        parentManifest.path(field).forEach(item -> values.add(item.asText()));
        ArrayNode merged = Json.mapper().createArrayNode();
        values.forEach(merged::add);
        effective.set(field, merged);
    }
}

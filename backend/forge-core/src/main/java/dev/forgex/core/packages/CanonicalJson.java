package dev.forgex.core.packages;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic JSON serialization used for content hashing (ADR-022).
 *
 * <p>Object keys are sorted recursively, output uses no insignificant whitespace, strings use
 * Jackson's JSON escaping and numbers keep the shortest round-trip form produced by Jackson. This
 * is the ForgeX canonical form; plan hashing in the resolver must use the same implementation.
 */
public final class CanonicalJson {

    private CanonicalJson() {}

    public static String serialize(JsonNode node) {
        return canonicalize(node).toString();
    }

    private static JsonNode canonicalize(JsonNode node) {
        if (node instanceof ObjectNode object) {
            ObjectNode sorted = Json.mapper().createObjectNode();
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            names.sort(String::compareTo);
            for (String name : names) {
                sorted.set(name, canonicalize(object.get(name)));
            }
            return sorted;
        }
        if (node instanceof ArrayNode array) {
            ArrayNode copy = Json.mapper().createArrayNode();
            array.forEach(item -> copy.add(canonicalize(item)));
            return copy;
        }
        return node;
    }
}

package dev.forgex.core.generator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.packages.Json;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Converts JsonNode values to plain Java maps/lists so FreeMarker never sees framework objects. */
public final class SimpleModel {

    private SimpleModel() {}

    public static Object toPlain(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isObject()) {
            Map<String, Object> map = new LinkedHashMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                map.put(field.getKey(), toPlain(field.getValue()));
            }
            return map;
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>();
            node.forEach(item -> list.add(toPlain(item)));
            return list;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        return node.asText();
    }

    public static ObjectNode emptyObject() {
        return Json.mapper().createObjectNode();
    }

    static ObjectNode deepMerge(ObjectNode base, ObjectNode overlay, String path, List<String> conflicts) {
        ObjectNode merged = base.deepCopy();
        Iterator<Map.Entry<String, JsonNode>> fields = overlay.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String keyPath = path.isEmpty() ? entry.getKey() : path + "." + entry.getKey();
            JsonNode existing = merged.get(entry.getKey());
            JsonNode incoming = entry.getValue();
            if (existing == null) {
                merged.set(entry.getKey(), incoming.deepCopy());
            } else if (existing.isObject() && incoming.isObject()) {
                merged.set(entry.getKey(), deepMerge((ObjectNode) existing, (ObjectNode) incoming, keyPath, conflicts));
            } else if (existing.isArray() && incoming.isArray()) {
                ArrayNode combined = Json.mapper().createArrayNode();
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (JsonNode item : existing) {
                    combined.add(item);
                    seen.add(item.toString());
                }
                for (JsonNode item : incoming) {
                    if (seen.add(item.toString())) {
                        combined.add(item);
                    }
                }
                merged.set(entry.getKey(), combined);
            } else if (!existing.equals(incoming)) {
                conflicts.add(keyPath + " (" + existing + " vs " + incoming + ")");
            }
        }
        return merged;
    }

    /** Sorts object keys recursively for deterministic YAML output. */
    static ObjectNode sortedCopy(JsonNode node) {
        if (!(node instanceof ObjectNode object)) {
            return Json.mapper().createObjectNode();
        }
        TreeMap<String, JsonNode> sorted = new TreeMap<>();
        object.fields().forEachRemaining(entry -> sorted.put(entry.getKey(), entry.getValue()));
        ObjectNode copy = Json.mapper().createObjectNode();
        sorted.forEach((key, value) -> {
            if (value.isObject()) {
                copy.set(key, sortedCopy(value));
            } else {
                copy.set(key, value);
            }
        });
        return copy;
    }
}

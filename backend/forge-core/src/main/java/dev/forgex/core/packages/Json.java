package dev.forgex.core.packages;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import java.util.List;

/** Shared Jackson access for manifest parsing and canonical serialization. */
public final class Json {

    private static final ObjectMapper JSON = new ObjectMapper().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private Json() {}

    public static ObjectMapper mapper() {
        return JSON;
    }

    public static JsonNode parseJson(String content) {
        try {
            return JSON.readTree(content);
        } catch (JsonProcessingException e) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Content is not valid JSON", e);
        }
    }

    /** Parses a YAML manifest document. Size limits are enforced by the archive inspector. */
    public static JsonNode parseYaml(String content) {
        try {
            return YAML.readTree(content);
        } catch (Exception e) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Content is not valid YAML", e);
        }
    }

    public static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "Could not serialize JSON", e);
        }
    }

    public static <T> T convert(JsonNode node, Class<T> type) {
        try {
            return JSON.treeToValue(node, type);
        } catch (JsonProcessingException e) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Content does not match expected shape", e);
        }
    }

    public static List<String> stringList(JsonNode arrayNode) {
        List<String> values = new java.util.ArrayList<>();
        if (arrayNode != null && arrayNode.isArray()) {
            arrayNode.forEach(item -> values.add(item.asText()));
        }
        return List.copyOf(values);
    }
}

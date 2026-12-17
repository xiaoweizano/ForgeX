package dev.forgex.core.generator;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Structured merge for {@code .properties} configuration slots: keys merge with later fragments
 * overriding earlier values (the standard properties override semantics, matching the YAML slot's
 * scalar handling), output is written deterministically with keys sorted and standard escaping.
 * Comments and blank lines are not preserved — determinism wins.
 */
public final class PropertiesMergeSupport {

    private PropertiesMergeSupport() {}

    public static byte[] merge(String targetPath, byte[] base, List<byte[]> fragments) {
        TreeMap<String, String> merged = new TreeMap<>();
        List<byte[]> inputs = new ArrayList<>();
        inputs.add(base);
        inputs.addAll(fragments);
        for (int i = 0; i < inputs.size(); i++) {
            Properties parsed = new Properties();
            try (InputStream stream = new java.io.ByteArrayInputStream(inputs.get(i))) {
                parsed.load(new StringReader(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
            } catch (IOException | IllegalArgumentException e) {
                String label = i == 0 ? "Base properties file" : "A provider configuration fragment";
                throw GenerationException.blocked(
                        "MERGE_FAILED",
                        label + " for '" + targetPath + "' is not a valid .properties document.",
                        "Fix the properties content; \\uXXXX escapes must be well-formed.");
            }
            for (String key : parsed.stringPropertyNames()) {
                merged.put(key, parsed.getProperty(key));
            }
        }
        var output = new StringBuilder();
        for (Map.Entry<String, String> entry : merged.entrySet()) {
            output.append(escape(entry.getKey(), true))
                    .append('=')
                    .append(escape(entry.getValue(), false))
                    .append('\n');
        }
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Standard java.util.Properties escaping: backslashes, control characters and delimiters. */
    private static String escape(String value, boolean isKey) {
        var builder = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            switch (current) {
                case '\\' -> builder.append("\\\\");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                case '\f' -> builder.append("\\f");
                case '=' -> builder.append(isKey ? "\\=" : "=");
                case ':' -> builder.append(isKey ? "\\:" : ":");
                case '#', '!' -> builder.append(isKey ? "\\" + current : current);
                // Keys escape every space (unescaped spaces end the key); values only escape a
                // leading space, interior spaces are literal.
                case ' ' -> builder.append(isKey || i == 0 ? "\\ " : " ");
                default -> builder.append(current);
            }
        }
        return builder.toString();
    }
}

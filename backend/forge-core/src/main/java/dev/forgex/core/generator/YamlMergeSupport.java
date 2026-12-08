package dev.forgex.core.generator;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.Json;
import dev.forgex.core.resolver.PlanDiagnostic;
import java.util.ArrayList;
import java.util.List;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

/**
 * Structured YAML merge used by config slots: maps merge recursively, lists concatenate with
 * duplicate removal, scalar conflicts block generation instead of silently picking a winner.
 * Output is written with SnakeYAML's default block dumper (plain scalars, no digit grouping).
 */
public final class YamlMergeSupport {

    private static final Yaml DUMPER = createDumper();

    private static Yaml createDumper() {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setIndent(2);
        return new Yaml(options);
    }

    private YamlMergeSupport() {}

    public static byte[] merge(String targetPath, byte[] base, List<byte[]> fragments) {
        JsonNode merged;
        try {
            merged = parse(base);
        } catch (RuntimeException e) {
            throw GenerationException.blocked(
                    "MERGE_FAILED",
                    "Base YAML file '" + targetPath + "' could not be parsed.",
                    "Fix the template's YAML content.");
        }
        List<String> conflicts = new ArrayList<>();
        for (byte[] fragment : fragments) {
            JsonNode overlay;
            try {
                overlay = parse(fragment);
            } catch (RuntimeException e) {
                throw GenerationException.blocked(
                        "MERGE_FAILED",
                        "A provider configuration fragment for '" + targetPath + "' is not valid YAML.",
                        "Fix the provider's configuration template.");
            }
            if (!(merged instanceof com.fasterxml.jackson.databind.node.ObjectNode baseObject)
                    || !(overlay instanceof com.fasterxml.jackson.databind.node.ObjectNode overlayObject)) {
                throw GenerationException.blocked(
                        "MERGE_FAILED",
                        "YAML configuration fragments for '" + targetPath + "' must be mappings.",
                        "Use a top-level mapping in the provider configuration template.");
            }
            merged = SimpleModel.deepMerge(baseObject, overlayObject, "", conflicts);
        }
        if (!conflicts.isEmpty()) {
            throw new GenerationException(
                    GenerationException.Kind.BLOCKED,
                    List.of(PlanDiagnostic.blocked(
                            "CONFIG_MERGE_CONFLICT",
                            "Conflicting configuration values for '" + targetPath + "': " + conflicts + ".",
                            "Providers must not set the same key to different values; align the configuration.")));
        }
        try {
            Object plain = SimpleModel.toPlain(SimpleModel.sortedCopy(merged));
            String output = DUMPER.dump(plain);
            if (!output.endsWith("\n")) {
                output = output + "\n";
            }
            return output.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            throw GenerationException.failed("MERGE_FAILED", "Could not serialize merged YAML.");
        }
    }

    private static JsonNode parse(byte[] content) {
        try {
            return Json.parseYaml(new String(content, java.nio.charset.StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid yaml", e);
        }
    }
}

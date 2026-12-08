package dev.forgex.core.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.validator.ManifestValidationResult;
import dev.forgex.core.validator.ManifestValidator;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Security-focused generator tests: package-declared output paths must not escape the generation
 * workspace, and YAML merges must reject non-data YAML payloads (global tags, multi documents) and
 * quote hostile scalar values so nothing outside the declared value is ever written.
 */
class GeneratorSecurityTest {

    private final ManifestValidator validator = new ManifestValidator();

    @Test
    void traversalAndAbsoluteOutputTargetsAreRejectedByManifestValidation() {
        for (String target : List.of("../evil.java", "/etc/evil.java", "a/../../evil.java", "src\\evil.java")) {
            byte[] manifest = """
                    {
                      "schemaVersion": "1",
                      "id": "org.example.provider",
                      "version": "1.0.0",
                      "name": "Example",
                      "description": "Example",
                      "category": "identity",
                      "license": "Apache-2.0",
                      "capabilities": [{"id": "authentication", "level": "implementation", "selection": "primary"}],
                      "configurationSchema": "schemas/configuration.schema.json",
                      "generation": {
                        "templateRoot": "templates",
                        "requiresSlots": ["source"],
                        "contributions": [
                          {"slot": "source", "source": "templates/source/Evil.java.ftl",
                           "target": "%s", "strategy": "create"}
                        ]
                      }
                    }
                    """.formatted(target).getBytes(StandardCharsets.UTF_8);
            Map<String, byte[]> contents = new java.util.LinkedHashMap<>();
            contents.put("provider.yaml", manifest);
            contents.put("schemas/configuration.schema.json", "{\"type\":\"object\"}".getBytes(StandardCharsets.UTF_8));
            contents.put("templates/source/Evil.java.ftl", "package x;".getBytes(StandardCharsets.UTF_8));
            ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest, contents);
            assertThat(result.hasErrors())
                    .as("output target '%s' must be rejected", target)
                    .isTrue();
        }
    }

    @Test
    void yamlGlobalTagsAreRejectedInsteadOfExecuted() {
        byte[] base = "spring:\n  application:\n    name: demo\n".getBytes(StandardCharsets.UTF_8);
        byte[] malicious =
                "!!javax.script.ScriptEngineManager [!!java.lang.ClassLoader [[!!java.net.URLClassLoader []]]]\n"
                        .getBytes(StandardCharsets.UTF_8);
        // The payload must be blocked before any code could run; the exact blocked reason depends
        // on whether the parser rejects the tag or merely fails to see a mapping.
        assertThatThrownBy(() -> YamlMergeSupport.merge("src/main/resources/application.yml", base, List.of(malicious)))
                .isInstanceOf(GenerationException.class);
    }

    @Test
    void multiDocumentPayloadsCannotInjectKeys() {
        byte[] base = "spring:\n  application:\n    name: demo\n".getBytes(StandardCharsets.UTF_8);
        byte[] fragment = "forgex:\n  ok: true\n---\ninjected:\n  key: true\n".getBytes(StandardCharsets.UTF_8);
        // Only the first document is merged; a second document cannot inject configuration.
        byte[] merged = YamlMergeSupport.merge("src/main/resources/application.yml", base, List.of(fragment));
        JsonNode reparsed = Json.parseYaml(new String(merged, StandardCharsets.UTF_8));
        assertThat(reparsed.has("injected")).isFalse();
        assertThat(reparsed.path("forgex").path("ok").asBoolean()).isTrue();
    }

    @Test
    void hostileScalarValuesStayValues() {
        byte[] base = "spring:\n  application:\n    name: demo\n".getBytes(StandardCharsets.UTF_8);
        // A value that tries to escape its quoting context and inject sibling keys, plus a YAML
        // indicator character, must round-trip as the same string value.
        byte[] fragment = "forgex:\n  payload: \"x\\\"\\ny: injected\\n  z: true\"\n  indicator: \"a: b\"\n"
                .getBytes(StandardCharsets.UTF_8);
        byte[] merged = YamlMergeSupport.merge("src/main/resources/application.yml", base, List.of(fragment));
        JsonNode reparsed = Json.parseYaml(new String(merged, StandardCharsets.UTF_8));
        assertThat(reparsed.path("forgex").path("payload").asText()).isEqualTo("x\"\ny: injected\n  z: true");
        assertThat(reparsed.path("forgex").path("indicator").asText()).isEqualTo("a: b");
        // No sibling keys materialized next to the payload value.
        assertThat(reparsed.path("forgex").size()).isEqualTo(2);
        assertThat(reparsed.path("spring").path("application").path("name").asText())
                .isEqualTo("demo");
    }
}

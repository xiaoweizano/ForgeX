package dev.forgex.core.validator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.PackageType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates a package manifest against the frozen JSON Schema plus the semantic rules that a schema
 * cannot express (see {@code schemas/README.md}).
 *
 * <p>The JSON Schemas bundled with this module are the runtime copies of the authoring sources in
 * the repository {@code schemas/} directory; a contract test guards against drift.
 */
public final class ManifestValidator {

    private static final ObjectMapper MAPPER = Json.mapper();
    private static final JsonSchemaFactory SCHEMA_FACTORY =
            JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    private static final JsonSchema PROVIDER_SCHEMA = load("/schemas/manifest/provider-manifest.schema.json");
    private static final JsonSchema TEMPLATE_SCHEMA = load("/schemas/manifest/template-manifest.schema.json");

    public ManifestValidationResult validate(
            PackageType type, byte[] manifestBytes, Map<String, byte[]> archiveContents) {
        var diagnostics = new ArrayList<ValidationDiagnostic>();
        String text = new String(manifestBytes, StandardCharsets.UTF_8);

        final JsonNode manifest;
        try {
            manifest = Json.parseYaml(text);
        } catch (RuntimeException e) {
            diagnostics.add(ValidationDiagnostic.error(
                    "MANIFEST_UNREADABLE",
                    "/" + type.manifestFilename(),
                    "The manifest could not be parsed as YAML.",
                    "Fix the YAML syntax; anchors that build object graphs are not supported."));
            return new ManifestValidationResult(new PackageValidationReport(diagnostics), null);
        }
        if (manifest == null || !manifest.isObject()) {
            diagnostics.add(ValidationDiagnostic.error(
                    "MANIFEST_UNREADABLE",
                    "/" + type.manifestFilename(),
                    "The manifest must be a YAML mapping.",
                    "Rewrite the manifest as a key/value document."));
            return new ManifestValidationResult(new PackageValidationReport(diagnostics), null);
        }

        JsonSchema schema = type == PackageType.PROVIDER ? PROVIDER_SCHEMA : TEMPLATE_SCHEMA;
        Set<ValidationMessage> schemaErrors = schema.validate(manifest);
        for (ValidationMessage error : schemaErrors) {
            diagnostics.add(ValidationDiagnostic.error(
                    "MANIFEST_SCHEMA_INVALID",
                    error.getInstanceLocation().toString(),
                    error.getMessage(),
                    "Align the manifest with schema version 1."));
        }

        if (type == PackageType.PROVIDER) {
            validateProvider(manifest, archiveContents, diagnostics);
        } else {
            validateTemplate(manifest, archiveContents, diagnostics);
        }

        return new ManifestValidationResult(new PackageValidationReport(diagnostics), manifest);
    }

    private void validateProvider(
            JsonNode manifest, Map<String, byte[]> contents, List<ValidationDiagnostic> diagnostics) {
        Set<String> capabilityIds = new HashSet<>();
        for (JsonNode capability : manifest.path("capabilities")) {
            if (!capabilityIds.add(capability.path("id").asText())) {
                diagnostics.add(ValidationDiagnostic.error(
                        "DUPLICATE_CAPABILITY",
                        "/capabilities",
                        "Capability '" + capability.path("id").asText() + "' is declared twice.",
                        "Declare each capability implementation once."));
            }
        }

        Set<String> requirements = new HashSet<>();
        for (JsonNode requirement : manifest.path("requires")) {
            if (!requirements.add(requirement.path("capability").asText())) {
                diagnostics.add(ValidationDiagnostic.error(
                        "DUPLICATE_REQUIREMENT",
                        "/requires",
                        "Capability requirement '"
                                + requirement.path("capability").asText()
                                + "' is declared twice.",
                        "Declare each requirement once."));
            }
        }

        Set<String> dependencies = new HashSet<>();
        for (JsonNode dependency : manifest.path("dependencies")) {
            String key = dependency.path("groupId").asText()
                    + ":"
                    + dependency.path("artifactId").asText()
                    + (dependency.hasNonNull("classifier")
                            ? ":" + dependency.get("classifier").asText()
                            : "");
            if (!dependencies.add(key)) {
                diagnostics.add(ValidationDiagnostic.error(
                        "DUPLICATE_DEPENDENCY",
                        "/dependencies",
                        "Dependency '" + key + "' is declared twice.",
                        "Declare each Maven coordinate once."));
            }
            if ("import".equals(dependency.path("scope").asText())) {
                diagnostics.add(ValidationDiagnostic.warning(
                        "BOM_IMPORT_DECLARED",
                        "/dependencies",
                        "Dependency '"
                                + key
                                + "' uses BOM import; resolution requires a catalog-declared BOM (ADR-021).",
                        "Prefer direct pinned dependencies from the compatibility catalog."));
            }
        }

        Set<String> environments = new HashSet<>();
        for (JsonNode variable : manifest.path("generation").path("environment")) {
            if (!environments.add(variable.path("name").asText())) {
                diagnostics.add(ValidationDiagnostic.error(
                        "DUPLICATE_ENVIRONMENT",
                        "/generation/environment",
                        "Environment variable '" + variable.path("name").asText() + "' is declared twice.",
                        "Declare each environment variable once."));
            }
        }

        String templateRoot = manifest.path("generation").path("templateRoot").asText();
        Set<String> contributions = new HashSet<>();
        JsonNode contributionNodes = manifest.path("generation").path("contributions");
        for (int i = 0; i < contributionNodes.size(); i++) {
            JsonNode contribution = contributionNodes.get(i);
            String source = contribution.path("source").asText();
            String pointer = "/generation/contributions/" + i + "/source";
            if (!contributions.add(source)) {
                diagnostics.add(ValidationDiagnostic.error(
                        "DUPLICATE_CONTRIBUTION",
                        pointer,
                        "Source file '" + source + "' is contributed twice.",
                        "Declare each contribution once."));
            }
            if (hasDotSegment(source) || !source.startsWith(templateRoot + "/")) {
                diagnostics.add(ValidationDiagnostic.error(
                        "SOURCE_OUTSIDE_TEMPLATE_ROOT",
                        pointer,
                        "Contribution source '" + source + "' must live under '" + templateRoot + "/'.",
                        "Move the file under the declared template root."));
                continue;
            }
            if (!contents.containsKey(source)) {
                diagnostics.add(ValidationDiagnostic.error(
                        "MANIFEST_REFERENCE_MISSING",
                        pointer,
                        "Contribution source '" + source + "' does not exist in the archive.",
                        "Add the referenced file to the package."));
            }
        }

        String configurationSchema = manifest.path("configurationSchema").asText(null);
        if (configurationSchema != null) {
            checkReferencedSchema(
                    diagnostics, contents, configurationSchema, "CONFIG_SCHEMA_MISSING", "CONFIG_SCHEMA_INVALID");
        }
    }

    private void validateTemplate(
            JsonNode manifest, Map<String, byte[]> contents, List<ValidationDiagnostic> diagnostics) {
        Set<String> outputTargets = new HashSet<>();
        JsonNode files = manifest.path("files");
        for (int i = 0; i < files.size(); i++) {
            JsonNode file = files.get(i);
            String source = file.path("source").asText();
            String target = file.path("target").asText();
            if (!outputTargets.add(target)) {
                diagnostics.add(ValidationDiagnostic.error(
                        "DUPLICATE_OUTPUT_TARGET",
                        "/files/" + i + "/target",
                        "Output target '" + target + "' is declared twice.",
                        "Declare each output path once; providers may merge into a slot instead."));
            }
            if (!contents.containsKey(source)) {
                diagnostics.add(ValidationDiagnostic.error(
                        "MANIFEST_REFERENCE_MISSING",
                        "/files/" + i + "/source",
                        "Template source '" + source + "' does not exist in the archive.",
                        "Add the referenced file to the package."));
            }
        }

        Set<String> slotIds = new HashSet<>();
        Set<String> slotTargets = new HashSet<>();
        JsonNode slots = manifest.path("slots");
        for (JsonNode slot : slots) {
            if (!slotIds.add(slot.path("id").asText())) {
                diagnostics.add(ValidationDiagnostic.error(
                        "DUPLICATE_SLOT",
                        "/slots",
                        "Slot '" + slot.path("id").asText() + "' is declared twice.",
                        "Declare each slot once."));
            }
            if (slot.hasNonNull("target") && !slotTargets.add(slot.get("target").asText())) {
                diagnostics.add(ValidationDiagnostic.error(
                        "SLOT_TARGET_DUPLICATE",
                        "/slots",
                        "Slot target '" + slot.get("target").asText() + "' is shared by multiple slots.",
                        "Give every dependency, configuration and documentation slot its own target."));
            }
        }

        for (JsonNode buildSystem : manifest.path("buildSystems")) {
            if ("gradle".equals(buildSystem.asText())) {
                diagnostics.add(ValidationDiagnostic.warning(
                        "GRADLE_DECLARED",
                        "/buildSystems",
                        "Gradle is declared; the V1 resolver blocks Gradle until a combination is verified"
                                + " (ADR-010).",
                        "Keep Maven as the supported build system for V1."));
            }
        }

        String parametersSchema = manifest.path("parametersSchema").asText(null);
        if (parametersSchema != null) {
            checkReferencedSchema(
                    diagnostics, contents, parametersSchema, "PARAMETERS_SCHEMA_MISSING", "PARAMETERS_SCHEMA_INVALID");
        }

        JsonNode tests = manifest.path("tests");
        if (tests.isObject()) {
            for (String field : List.of("fixtureParameters", "expectedTree")) {
                String path = tests.path(field).asText(null);
                if (path != null && !contents.containsKey(path)) {
                    diagnostics.add(ValidationDiagnostic.error(
                            "FIXTURE_MISSING",
                            "/tests/" + field,
                            "Declared fixture '" + path + "' does not exist in the archive.",
                            "Add the fixture file to the package."));
                }
            }
        }
    }

    private static boolean hasDotSegment(String path) {
        for (String segment : path.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..")) {
                return true;
            }
        }
        return false;
    }

    private void checkReferencedSchema(
            List<ValidationDiagnostic> diagnostics,
            Map<String, byte[]> contents,
            String path,
            String missingCode,
            String invalidCode) {
        byte[] content = contents.get(path);
        if (content == null) {
            diagnostics.add(ValidationDiagnostic.error(
                    missingCode,
                    "/" + path,
                    "Referenced schema '" + path + "' does not exist in the archive.",
                    "Add the JSON Schema file to the package."));
            return;
        }
        try {
            JsonNode schemaNode = MAPPER.readTree(content);
            SCHEMA_FACTORY.getSchema(schemaNode);
        } catch (IOException | RuntimeException e) {
            diagnostics.add(ValidationDiagnostic.error(
                    invalidCode,
                    "/" + path,
                    "Referenced schema '" + path + "' is not a valid JSON Schema document.",
                    "Fix the JSON Schema; see schemas/README.md for the supported draft."));
        }
    }

    private static JsonSchema load(String resource) {
        try (InputStream stream = ManifestValidator.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled schema resource: " + resource);
            }
            JsonNode node = MAPPER.readTree(stream);
            return SCHEMA_FACTORY.getSchema(node);
        } catch (IOException e) {
            throw new IllegalStateException("Could not load bundled schema resource: " + resource, e);
        }
    }
}

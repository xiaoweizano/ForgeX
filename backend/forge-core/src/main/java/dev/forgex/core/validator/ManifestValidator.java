package dev.forgex.core.validator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.resolver.VersionRange;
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
    /**
     * Diagnostics are an English-language product surface; without an explicit locale the schema
     * library localizes messages to the JVM default (e.g. Chinese on zh_CN hosts), which would make
     * server reports and CLI output drift per host.
     */
    private static final com.networknt.schema.SchemaValidatorsConfig DIAGNOSTIC_CONFIG =
            com.networknt.schema.SchemaValidatorsConfig.builder()
                    .locale(java.util.Locale.US)
                    .build();

    private static final JsonNode PROVIDER_SCHEMA_NODE = loadNode("/schemas/manifest/provider-manifest.schema.json");
    private static final JsonNode TEMPLATE_SCHEMA_NODE = loadNode("/schemas/manifest/template-manifest.schema.json");
    private static final JsonSchema PROVIDER_SCHEMA = SCHEMA_FACTORY.getSchema(PROVIDER_SCHEMA_NODE, DIAGNOSTIC_CONFIG);
    private static final JsonSchema TEMPLATE_SCHEMA = SCHEMA_FACTORY.getSchema(TEMPLATE_SCHEMA_NODE, DIAGNOSTIC_CONFIG);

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
                    schemaRemediation(error, type)));
        }

        if (type == PackageType.PROVIDER) {
            validateProvider(manifest, archiveContents, diagnostics);
        } else {
            validateTemplate(manifest, archiveContents, diagnostics);
        }

        return new ManifestValidationResult(new PackageValidationReport(diagnostics), manifest);
    }

    /**
     * Turns the raw schema-library message into a concrete fix. The original message is kept as the
     * diagnostic message; only the remediation hint is upgraded (V1.1 manifest diagnostics). The
     * schema library runs with an explicit US locale so these patterns are stable across hosts.
     */
    private static String schemaRemediation(ValidationMessage error, PackageType type) {
        String message = error.getMessage();
        java.util.regex.Matcher missing = java.util.regex.Pattern.compile("required property '([^']+)' not found")
                .matcher(message);
        if (missing.find()) {
            String field = missing.group(1);
            String hint = REQUIRED_FIELD_HINTS.get(field);
            return "Add the required manifest field '" + field + "'. "
                    + (hint != null ? hint : "See the schema v1 reference in docs/PROVIDER_SPEC.md.");
        }
        if (message.contains("does not match pattern")) {
            String location = String.valueOf(error.getInstanceLocation());
            if (location.endsWith("/id")) {
                return "Package ids are reverse-DNS lowercase, e.g. org.example.capability."
                        + type.apiName()
                        + ". Segments may contain lowercase letters, digits and dashes.";
            }
            if (location.endsWith("/version")) {
                return "Versions are SemVer 2.0.0, e.g. 1.0.0 or 1.2.0-beta.1. Versions are immutable"
                        + " once published; publish a new version instead of editing one.";
            }
            return "Check the documented format for this field; schema v1 patterns are defined in"
                    + " schemas/manifest/" + type.manifestFilename() + ".";
        }
        java.util.regex.Matcher extra = java.util.regex.Pattern.compile(
                        "property '([^']+)' is not defined in the schema")
                .matcher(message);
        if (extra.find()) {
            String unknown = extra.group(1);
            String location = String.valueOf(error.getInstanceLocation());
            boolean topLevel = location.isEmpty() || "/".equals(location) || "$".equals(location);
            if (topLevel) {
                String suggestion = closestField(unknown, type);
                if (suggestion != null) {
                    return "Unknown manifest field '" + unknown + "'. Did you mean '" + suggestion
                            + "'? Schema v1 rejects unknown fields; see docs/PROVIDER_SPEC.md.";
                }
            }
            return "Schema v1 rejects unknown fields; remove '" + unknown
                    + "' or check the spelling against the schema v1 reference.";
        }
        return "Align the manifest with schema version 1; the frozen schemas live in"
                + " schemas/manifest/ and are documented in docs/PROVIDER_SPEC.md.";
    }

    /** Suggests the closest known top-level field for a misspelled one (edit distance <= 2). */
    private static String closestField(String unknown, PackageType type) {
        JsonNode properties =
                (type == PackageType.PROVIDER ? PROVIDER_SCHEMA_NODE : TEMPLATE_SCHEMA_NODE).path("properties");
        String best = null;
        int bestDistance = 3;
        for (java.util.Iterator<String> it = properties.fieldNames(); it.hasNext(); ) {
            String candidate = it.next();
            int distance = editDistance(unknown.toLowerCase(java.util.Locale.ROOT), candidate);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private static int editDistance(String left, String right) {
        int[] previous = new int[right.length() + 1];
        int[] current = new int[right.length() + 1];
        for (int j = 0; j <= right.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= left.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= right.length(); j++) {
                int substitution = previous[j - 1] + (left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), substitution);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[right.length()];
    }

    /** Concrete fixes for the manifest fields authors most often forget or misspell. */
    private static final Map<String, String> REQUIRED_FIELD_HINTS = Map.ofEntries(
            Map.entry("schemaVersion", "Set schemaVersion to the literal string \"1\"."),
            Map.entry("id", "Use a reverse-DNS lowercase id, e.g. org.example.capability.provider."),
            Map.entry("version", "Use SemVer 2.0.0, e.g. 1.0.0."),
            Map.entry("description", "Describe what the package contributes in one or two sentences."),
            Map.entry(
                    "category",
                    "Use one of: identity, authorization, data-access, database, cache,"
                            + " system-foundation, observability, integration, developer-productivity,"
                            + " deployment."),
            Map.entry("maintainers", "List at least one maintainer: maintainers: [{name: ...}]."),
            Map.entry("license", "Use an SPDX expression such as Apache-2.0."),
            Map.entry("capabilities", "Declare implementations: capabilities: [{id, level, features: [...]}]."),
            Map.entry("compatibility", "Declare java and buildTools; add templates/providers entries to narrow usage."),
            Map.entry("generation", "Declare templateRoot and at least one contribution (slot, source, strategy)."),
            Map.entry("minimumForgeXVersion", "Use a version range such as \">=0.7.0 <1.0.0\"."),
            Map.entry(
                    "projectKind",
                    "Use one of: java-basic, java-multi-module, spring-boot-web, spring-boot-mybatis,"
                            + " spring-boot-web-jpa, spring-boot-jpa, spring-boot-enterprise, kotlin-gradle-service,"
                            + " node-ts-service, python-pytest-service, go-http-service, node-ts-event-service,"
                            + " web-typescript-app, dotnet-web-api."),
            Map.entry("buildSystems", "Use [maven] for V1; Gradle is blocked until verified."),
            Map.entry(
                    "parametersSchema",
                    "Point at the package-relative JSON Schema, e.g. schemas/parameters.schema.json."),
            Map.entry("files", "Declare outputs: files: [{source, target, strategy}]."),
            Map.entry("slots", "Declare the extension slots providers may contribute to."));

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

        // V1.2 CRUD scaffolding templates follow the same source rules as contributions.
        JsonNode scaffoldingEntries = manifest.path("generation").path("scaffolding");
        for (int i = 0; i < scaffoldingEntries.size(); i++) {
            JsonNode entry = scaffoldingEntries.get(i);
            String source = entry.path("source").asText();
            String pointer = "/generation/scaffolding/" + i + "/source";
            if (hasDotSegment(source) || !source.startsWith(templateRoot + "/")) {
                diagnostics.add(ValidationDiagnostic.error(
                        "SOURCE_OUTSIDE_TEMPLATE_ROOT",
                        pointer,
                        "Scaffolding source '" + source + "' must live under '" + templateRoot + "/'.",
                        "Move the file under the declared template root."));
                continue;
            }
            if (!contents.containsKey(source)) {
                diagnostics.add(ValidationDiagnostic.error(
                        "MANIFEST_REFERENCE_MISSING",
                        pointer,
                        "Scaffolding source '" + source + "' does not exist in the archive.",
                        "Add the referenced file to the package."));
            }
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

        JsonNode migrations = manifest.path("migrations");
        for (int i = 0; i < migrations.size(); i++) {
            JsonNode migration = migrations.get(i);
            for (String rangeField : List.of("from", "to")) {
                String range = migration.path(rangeField).asText(null);
                if (range == null || range.isBlank()) {
                    continue;
                }
                try {
                    VersionRange.parse(range);
                } catch (IllegalArgumentException e) {
                    diagnostics.add(ValidationDiagnostic.error(
                            "MIGRATION_RANGE_INVALID",
                            "/migrations/" + i + "/" + rangeField,
                            "Migration range '" + range + "' is not a valid version range.",
                            "Use a range such as \">=1.0.0 <2.0.0\"."));
                }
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

    private static JsonNode loadNode(String resource) {
        try (InputStream stream = ManifestValidator.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled schema resource: " + resource);
            }
            return MAPPER.readTree(stream);
        } catch (IOException e) {
            throw new IllegalStateException("Could not load bundled schema resource: " + resource, e);
        }
    }
}

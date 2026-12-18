package dev.forgex.core.resolver;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.Json;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Normalized, typed view of a project specification ({@code schemas/generation/project-spec.schema.json}).
 * Built only from documents that already passed JSON Schema validation.
 */
public record ProjectSpec(
        String templateId,
        String templateVersionRange,
        String groupId,
        String artifactId,
        String name,
        String description,
        String packageName,
        String projectVersion,
        String javaVersion,
        String buildSystem,
        String buildToolVersion,
        List<CapabilitySelection> capabilities,
        JsonNode parameters,
        List<ScaffoldTable> scaffolding,
        String outputFileName,
        boolean includeGenerationReport,
        List<String> acknowledgedWarnings) {

    public ProjectSpec {
        Objects.requireNonNull(templateId, "templateId");
        Objects.requireNonNull(templateVersionRange, "templateVersionRange");
        Objects.requireNonNull(groupId, "groupId");
        Objects.requireNonNull(artifactId, "artifactId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(packageName, "packageName");
        Objects.requireNonNull(projectVersion, "projectVersion");
        Objects.requireNonNull(javaVersion, "javaVersion");
        Objects.requireNonNull(buildSystem, "buildSystem");
        capabilities = List.copyOf(capabilities);
        scaffolding = List.copyOf(scaffolding);
        acknowledgedWarnings = List.copyOf(acknowledgedWarnings);
        if (description != null && description.isBlank()) {
            description = null;
        }
    }

    public String packagePath() {
        return packageName.replace('.', '/');
    }

    /** Backward-compatible constructor for callers that carry no scaffolding metadata. */
    public ProjectSpec(
            String templateId,
            String templateVersionRange,
            String groupId,
            String artifactId,
            String name,
            String description,
            String packageName,
            String projectVersion,
            String javaVersion,
            String buildSystem,
            String buildToolVersion,
            List<CapabilitySelection> capabilities,
            JsonNode parameters,
            String outputFileName,
            boolean includeGenerationReport,
            List<String> acknowledgedWarnings) {
        this(
                templateId,
                templateVersionRange,
                groupId,
                artifactId,
                name,
                description,
                packageName,
                projectVersion,
                javaVersion,
                buildSystem,
                buildToolVersion,
                capabilities,
                parameters,
                List.of(),
                outputFileName,
                includeGenerationReport,
                acknowledgedWarnings);
    }

    public static ProjectSpec parse(JsonNode spec) {
        Map<String, CapabilitySelection> selections = new LinkedHashMap<>();
        for (JsonNode selection : spec.path("capabilities")) {
            String capability = selection.path("capability").asText();
            String kind = selection.path("selection").asText("primary");
            JsonNode provider = selection.path("provider");
            String providerId = provider.hasNonNull("id") ? provider.path("id").asText() : null;
            String providerRange = provider.hasNonNull("versionRange")
                    ? provider.path("versionRange").asText()
                    : null;
            // Key by capability, selection kind and provider so two primaries for the same
            // capability survive parsing: the resolver owns the single-primary conflict rule, and
            // silently deduplicating them here would hide the conflict from the user.
            selections.put(
                    capability + "#" + kind + "#" + (providerId == null ? "-" : providerId),
                    new CapabilitySelection(
                            capability,
                            kind,
                            providerId,
                            providerRange,
                            selection.path("configuration").isObject()
                                    ? selection.get("configuration")
                                    : Json.mapper().createObjectNode()));
        }

        JsonNode output = spec.path("output");
        List<String> acknowledged = new ArrayList<>();
        JsonNode ackNode = spec.path("acknowledgedWarnings");
        if (ackNode.isArray()) {
            ackNode.forEach(item -> acknowledged.add(item.asText()));
        }
        List<ScaffoldTable> scaffolding = new ArrayList<>();
        for (JsonNode table : spec.path("scaffolding").path("tables")) {
            List<ScaffoldColumn> columns = new ArrayList<>();
            for (JsonNode column : table.path("columns")) {
                columns.add(new ScaffoldColumn(
                        column.path("name").asText(),
                        column.path("type").asText(),
                        column.path("nullable").asBoolean(false),
                        column.path("primaryKey").asBoolean(false),
                        column.hasNonNull("length") ? column.path("length").asInt() : null));
            }
            scaffolding.add(new ScaffoldTable(table.path("name").asText(), columns));
        }

        return new ProjectSpec(
                spec.path("template").path("id").asText(),
                spec.path("template").path("versionRange").asText(),
                spec.path("project").path("groupId").asText(),
                spec.path("project").path("artifactId").asText(),
                spec.path("project").path("name").asText(),
                spec.path("project").hasNonNull("description")
                        ? spec.path("project").path("description").asText()
                        : null,
                spec.path("project").path("packageName").asText(),
                spec.path("project").path("version").asText(),
                spec.path("project").path("javaVersion").asText("21"),
                spec.path("build").path("system").asText("maven"),
                spec.path("build").hasNonNull("toolVersion")
                        ? spec.path("build").path("toolVersion").asText()
                        : null,
                new ArrayList<>(selections.values()),
                spec.path("parameters").isObject()
                        ? spec.get("parameters")
                        : Json.mapper().createObjectNode(),
                scaffolding,
                output.hasNonNull("fileName") ? output.path("fileName").asText() : null,
                output.path("includeGenerationReport").asBoolean(true),
                acknowledged);
    }

    public record CapabilitySelection(
            String capability,
            String selection,
            String providerId,
            String providerVersionRange,
            JsonNode configuration) {}

    /** One CRUD scaffolding table (schema metadata, validated by the spec schema). */
    public record ScaffoldTable(String name, List<ScaffoldColumn> columns) {
        public ScaffoldTable {
            columns = List.copyOf(columns);
        }
    }

    /** One scaffolding column; {@code type} is the logical type from the spec schema. */
    public record ScaffoldColumn(String name, String type, boolean nullable, boolean primaryKey, Integer length) {}
}

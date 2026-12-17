package dev.forgex.core.generation;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.CanonicalJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Structural comparison of two immutable generation plans (V1.2): template, selected capabilities
 * (with their frozen configuration), Maven dependencies and output files. Only material differences
 * are reported; diagnostic ordering and plan ids are ignored. Pure function over the two plan
 * documents — the same logic backs the compare API, the CLI and the upcoming regeneration preview.
 */
public record PlanDiff(
        boolean identical,
        TemplateChange template,
        List<CapabilityChange> capabilities,
        List<DependencyChange> dependencies,
        List<FileChange> files) {

    public PlanDiff {
        Objects.requireNonNull(template, "template");
        capabilities = List.copyOf(capabilities);
        dependencies = List.copyOf(dependencies);
        files = List.copyOf(files);
    }

    public static PlanDiff diff(JsonNode left, JsonNode right) {
        TemplateChange template = diffTemplate(left.path("template"), right.path("template"));
        List<CapabilityChange> capabilities = diffCapabilities(left.path("capabilities"), right.path("capabilities"));
        List<DependencyChange> dependencies = diffDependencies(left.path("dependencies"), right.path("dependencies"));
        List<FileChange> files = diffFiles(left.path("files"), right.path("files"));
        boolean identical = template.kind().equals("unchanged")
                && capabilities.isEmpty()
                && dependencies.isEmpty()
                && files.isEmpty();
        return new PlanDiff(identical, template, capabilities, dependencies, files);
    }

    private static TemplateChange diffTemplate(JsonNode left, JsonNode right) {
        String leftId = left.path("id").asText();
        String rightId = right.path("id").asText();
        String leftVersion = left.path("version").asText();
        String rightVersion = right.path("version").asText();
        if (leftId.equals(rightId) && leftVersion.equals(rightVersion)) {
            return new TemplateChange("unchanged", leftId, rightId, leftVersion, rightVersion);
        }
        return new TemplateChange("changed", leftId, rightId, leftVersion, rightVersion);
    }

    private static List<CapabilityChange> diffCapabilities(JsonNode left, JsonNode right) {
        Map<String, JsonNode> leftMap = indexCapabilities(left);
        Map<String, JsonNode> rightMap = indexCapabilities(right);
        List<CapabilityChange> changes = new ArrayList<>();
        for (Map.Entry<String, JsonNode> entry : leftMap.entrySet()) {
            JsonNode other = rightMap.get(entry.getKey());
            if (other == null) {
                changes.add(capabilityChange("removed", entry.getValue(), null));
                continue;
            }
            if (!CanonicalJson.serialize(entry.getValue()).equals(CanonicalJson.serialize(other))) {
                changes.add(capabilityChange("changed", entry.getValue(), other));
            }
        }
        for (Map.Entry<String, JsonNode> entry : rightMap.entrySet()) {
            if (!leftMap.containsKey(entry.getKey())) {
                changes.add(capabilityChange("added", null, entry.getValue()));
            }
        }
        changes.sort((a, b) -> a.capability().compareTo(b.capability()));
        return changes;
    }

    private static Map<String, JsonNode> indexCapabilities(JsonNode capabilities) {
        Map<String, JsonNode> index = new LinkedHashMap<>();
        for (JsonNode capability : capabilities) {
            String key = capability.path("capability").asText() + "|"
                    + capability.path("selection").asText();
            index.put(key, capability);
        }
        return index;
    }

    private static CapabilityChange capabilityChange(String kind, JsonNode leftNode, JsonNode rightNode) {
        String node = leftNode != null
                ? leftNode.path("capability").asText()
                : rightNode.path("capability").asText();
        String selection = leftNode != null
                ? leftNode.path("selection").asText()
                : rightNode.path("selection").asText();
        return new CapabilityChange(
                kind,
                node,
                selection,
                leftNode == null ? null : leftNode.path("provider").path("id").asText(null),
                rightNode == null ? null : rightNode.path("provider").path("id").asText(null),
                leftNode == null ? null : CanonicalJson.serialize(leftNode.path("configuration")),
                rightNode == null ? null : CanonicalJson.serialize(rightNode.path("configuration")));
    }

    private static List<DependencyChange> diffDependencies(JsonNode left, JsonNode right) {
        Map<String, JsonNode> leftMap = new LinkedHashMap<>();
        for (JsonNode dependency : left) {
            leftMap.put(dependencyKey(dependency), dependency);
        }
        Map<String, JsonNode> rightMap = new LinkedHashMap<>();
        for (JsonNode dependency : right) {
            rightMap.put(dependencyKey(dependency), dependency);
        }
        List<DependencyChange> changes = new ArrayList<>();
        for (Map.Entry<String, JsonNode> entry : leftMap.entrySet()) {
            JsonNode other = rightMap.get(entry.getKey());
            if (other == null) {
                changes.add(dependencyChange("removed", entry.getValue(), null));
                continue;
            }
            if (!entry.getValue()
                            .path("version")
                            .asText()
                            .equals(other.path("version").asText())
                    || !entry.getValue()
                            .path("scope")
                            .asText("compile")
                            .equals(other.path("scope").asText("compile"))
                    || entry.getValue().path("optional").asBoolean(false)
                            != other.path("optional").asBoolean(false)) {
                changes.add(dependencyChange("changed", entry.getValue(), other));
            }
        }
        for (Map.Entry<String, JsonNode> entry : rightMap.entrySet()) {
            if (!leftMap.containsKey(entry.getKey())) {
                changes.add(dependencyChange("added", null, entry.getValue()));
            }
        }
        changes.sort((a, b) -> (a.groupId() + ":" + a.artifactId()).compareTo(b.groupId() + ":" + b.artifactId()));
        return changes;
    }

    private static String dependencyKey(JsonNode dependency) {
        return dependency.path("groupId").asText()
                + ":"
                + dependency.path("artifactId").asText()
                + (dependency.hasNonNull("classifier")
                        ? ":" + dependency.path("classifier").asText()
                        : "");
    }

    private static DependencyChange dependencyChange(String kind, JsonNode leftNode, JsonNode rightNode) {
        JsonNode source = leftNode != null ? leftNode : rightNode;
        return new DependencyChange(
                kind,
                source.path("groupId").asText(),
                source.path("artifactId").asText(),
                leftNode == null ? null : leftNode.path("version").asText(),
                rightNode == null ? null : rightNode.path("version").asText(),
                leftNode == null ? null : leftNode.path("scope").asText("compile"),
                rightNode == null ? null : rightNode.path("scope").asText("compile"));
    }

    private static List<FileChange> diffFiles(JsonNode left, JsonNode right) {
        Map<String, JsonNode> leftMap = new LinkedHashMap<>();
        for (JsonNode file : left) {
            leftMap.put(file.path("path").asText(), file);
        }
        Map<String, JsonNode> rightMap = new LinkedHashMap<>();
        for (JsonNode file : right) {
            rightMap.put(file.path("path").asText(), file);
        }
        List<FileChange> changes = new ArrayList<>();
        for (Map.Entry<String, JsonNode> entry : leftMap.entrySet()) {
            JsonNode other = rightMap.get(entry.getKey());
            if (other == null) {
                changes.add(fileChange("removed", entry.getValue(), null));
                continue;
            }
            if (!entry.getValue()
                            .path("strategy")
                            .asText()
                            .equals(other.path("strategy").asText())
                    || !entry.getValue()
                            .path("slot")
                            .asText("")
                            .equals(other.path("slot").asText(""))
                    || !entry.getValue()
                            .path("owner")
                            .asText("")
                            .equals(other.path("owner").asText(""))) {
                changes.add(fileChange("changed", entry.getValue(), other));
            }
        }
        for (Map.Entry<String, JsonNode> entry : rightMap.entrySet()) {
            if (!leftMap.containsKey(entry.getKey())) {
                changes.add(fileChange("added", null, entry.getValue()));
            }
        }
        changes.sort((a, b) -> a.path().compareTo(b.path()));
        return changes;
    }

    private static FileChange fileChange(String kind, JsonNode leftNode, JsonNode rightNode) {
        JsonNode source = leftNode != null ? leftNode : rightNode;
        return new FileChange(
                kind,
                source.path("path").asText(),
                leftNode == null ? null : leftNode.path("strategy").asText(),
                rightNode == null ? null : rightNode.path("strategy").asText(),
                leftNode == null ? null : leftNode.path("slot").asText(null),
                rightNode == null ? null : rightNode.path("slot").asText(null));
    }

    public record TemplateChange(String kind, String leftId, String rightId, String leftVersion, String rightVersion) {}

    public record CapabilityChange(
            String kind,
            String capability,
            String selection,
            String leftProvider,
            String rightProvider,
            String leftConfiguration,
            String rightConfiguration) {}

    public record DependencyChange(
            String kind,
            String groupId,
            String artifactId,
            String leftVersion,
            String rightVersion,
            String leftScope,
            String rightScope) {}

    public record FileChange(
            String kind, String path, String leftStrategy, String rightStrategy, String leftSlot, String rightSlot) {}
}

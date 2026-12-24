package dev.forgex.core.generation;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.resolver.VersionRange;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Declarative, advisory migration recipe declared on a template manifest (V3.3, ADR-047). Recipes
 * are data only — they are never executed; the upgrade assistant surfaces applicable recipes when
 * a generation job's template version crosses from one range to another, alongside its real plan
 * and file diff.
 */
public record TemplateMigration(
        String fromRange,
        String toRange,
        String notes,
        List<RenamedFile> renamedFiles,
        List<String> removedFiles,
        List<NewParameter> newParameters) {

    public TemplateMigration {
        Objects.requireNonNull(fromRange, "fromRange");
        Objects.requireNonNull(toRange, "toRange");
        Objects.requireNonNull(notes, "notes");
        renamedFiles = List.copyOf(renamedFiles);
        removedFiles = List.copyOf(removedFiles);
        newParameters = List.copyOf(newParameters);
    }

    /**
     * Recipes from {@code templateManifest} whose {@code from} range matches the previous template
     * version and whose {@code to} range matches the new template version. Malformed ranges are
     * ignored rather than failing the upgrade preview.
     */
    public static List<TemplateMigration> applicable(JsonNode templateManifest, String fromVersion, String toVersion) {
        if (templateManifest == null || fromVersion == null || toVersion == null || fromVersion.equals(toVersion)) {
            return List.of();
        }
        List<TemplateMigration> migrations = new ArrayList<>();
        for (JsonNode node : templateManifest.path("migrations")) {
            String from = node.path("from").asText("");
            String to = node.path("to").asText("");
            if (!matches(from, fromVersion) || !matches(to, toVersion)) {
                continue;
            }
            List<RenamedFile> renamedFiles = new ArrayList<>();
            for (JsonNode rename : node.path("renamedFiles")) {
                renamedFiles.add(new RenamedFile(
                        rename.path("from").asText(), rename.path("to").asText()));
            }
            List<String> removedFiles = new ArrayList<>();
            node.path("removedFiles").forEach(path -> removedFiles.add(path.asText()));
            List<NewParameter> newParameters = new ArrayList<>();
            for (JsonNode parameter : node.path("newParameters")) {
                newParameters.add(new NewParameter(
                        parameter.path("name").asText(),
                        parameter.path("description").asText()));
            }
            migrations.add(new TemplateMigration(
                    from, to, node.path("notes").asText(""), renamedFiles, removedFiles, newParameters));
        }
        return List.copyOf(migrations);
    }

    private static boolean matches(String range, String version) {
        if (range.isBlank()) {
            return false;
        }
        try {
            return VersionRange.parse(range).matches(version);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public record RenamedFile(String from, String to) {}

    public record NewParameter(String name, String description) {}
}

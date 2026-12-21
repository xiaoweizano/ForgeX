package dev.forgex.core.stacks;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An approved technology stack / golden path (V2.1): a named, administrator-curated combination of
 * a template, an optional build system, capability selections with concrete providers and default
 * parameters. Stored as a {@code golden-path.<id>} platform setting; the shape mirrors the
 * corresponding ProjectSpec fragments so a stack can pre-fill a wizard draft.
 */
public record GoldenPath(
        String id,
        String name,
        String description,
        TemplateRef template,
        BuildRef build,
        List<CapabilityRef> capabilities,
        Map<String, Object> parameters,
        Instant updatedAt,
        String updatedBy) {

    public GoldenPath {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        description = description == null ? "" : description;
        Objects.requireNonNull(template, "template");
        build = build == null ? new BuildRef("maven") : build;
        capabilities = List.copyOf(capabilities == null ? List.of() : capabilities);
        parameters = Map.copyOf(parameters == null ? Map.of() : parameters);
        Objects.requireNonNull(updatedAt, "updatedAt");
        updatedBy = updatedBy == null ? "system" : updatedBy;
    }

    public record TemplateRef(String id, String versionRange) {}

    public record BuildRef(String system) {}

    public record CapabilityRef(
            String capability, String selection, ProviderRef provider, Map<String, Object> configuration) {

        public CapabilityRef {
            Objects.requireNonNull(capability, "capability");
            selection = selection == null || selection.isBlank() ? "primary" : selection;
            Objects.requireNonNull(provider, "provider");
            configuration = Map.copyOf(configuration == null ? Map.of() : configuration);
        }
    }

    public record ProviderRef(String id, String versionRange) {}

    /** The administrator-authored part of a stack (PUT body); id and audit fields are server-owned. */
    public record Definition(
            String name,
            String description,
            TemplateRef template,
            BuildRef build,
            List<CapabilityRef> capabilities,
            Map<String, Object> parameters) {}
}

package dev.forgex.core.catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable snapshot of {@code catalog/compatibility.yaml}: the single source of truth for pinned
 * versions and verified toolchain combinations (ADR-024).
 */
public record CompatibilityCatalog(
        String catalogVersion,
        String updatedAt,
        String forgeXVersion,
        String manifestSchemaVersion,
        String javaRequired,
        List<String> javaTested,
        List<String> mavenSupported,
        List<String> mavenTested,
        List<String> nodeTested,
        Map<String, ArtifactPin> artifacts,
        Map<String, ProjectFamily> projectFamilies) {

    public CompatibilityCatalog {
        Objects.requireNonNull(catalogVersion, "catalogVersion");
        Objects.requireNonNull(artifacts, "artifacts");
        Objects.requireNonNull(projectFamilies, "projectFamilies");
        artifacts = Map.copyOf(artifacts);
        projectFamilies = Map.copyOf(projectFamilies);
        javaTested = List.copyOf(javaTested == null ? List.of() : javaTested);
        mavenSupported = List.copyOf(mavenSupported == null ? List.of() : mavenSupported);
        mavenTested = List.copyOf(mavenTested == null ? List.of() : mavenTested);
        nodeTested = List.copyOf(nodeTested == null ? List.of() : nodeTested);
    }

    public Optional<ArtifactPin> artifact(String key) {
        return Optional.ofNullable(artifacts.get(key));
    }

    public Optional<ProjectFamily> projectFamily(String id) {
        return Optional.ofNullable(projectFamilies.get(id));
    }

    public record ArtifactPin(
            String key, String groupId, String artifactId, String version, String kind, String usage, String license) {

        public ArtifactPin {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(groupId, "groupId");
            Objects.requireNonNull(artifactId, "artifactId");
            Objects.requireNonNull(version, "version");
        }

        public String coordinates() {
            return groupId + ":" + artifactId;
        }
    }

    public record ProjectFamily(
            String id,
            String templateId,
            String templateVersion,
            String buildSystem,
            String springBootVersion,
            String status,
            String buildTool,
            List<String> buildArgs,
            ScaffoldingTypes scaffoldingTypes) {

        public ProjectFamily {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(templateId, "templateId");
            Objects.requireNonNull(templateVersion, "templateVersion");
            Objects.requireNonNull(buildSystem, "buildSystem");
            Objects.requireNonNull(status, "status");
            buildArgs = List.copyOf(buildArgs == null ? List.of() : buildArgs);
        }

        public boolean isBlocked() {
            return "blocked".equals(status);
        }

        public boolean isVerified() {
            return "verified".equals(status);
        }

        /**
         * Catalog-driven build verification command for this family (V3.0, ADR-044); empty when
         * the family declares no {@code buildVerification} block and the resolver keeps its
         * legacy Maven default.
         */
        public Optional<List<String>> buildCommand() {
            if (buildTool == null || buildTool.isBlank()) {
                return Optional.empty();
            }
            List<String> command = new ArrayList<>();
            command.add(buildTool);
            command.addAll(buildArgs);
            return Optional.of(List.copyOf(command));
        }
    }

    /**
     * Language-specific scaffolding type mapping declared per project family (V3.2, ADR-046):
     * logical scaffolding type → language type and SQL column type template ({@code {length}}
     * is substituted with the column length, defaulting to 255).
     */
    public record ScaffoldingTypes(String language, Map<String, String> types, Map<String, String> sqlTypes) {

        public ScaffoldingTypes {
            Objects.requireNonNull(language, "language");
            types = Map.copyOf(types == null ? Map.of() : types);
            sqlTypes = Map.copyOf(sqlTypes == null ? Map.of() : sqlTypes);
        }
    }
}

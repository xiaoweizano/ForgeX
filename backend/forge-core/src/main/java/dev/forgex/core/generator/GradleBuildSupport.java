package dev.forgex.core.generator;

import dev.forgex.core.resolver.Resolver;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Structured dependency merge for Gradle build files (V1.2, ADR-010): the template marks the
 * injection point with a {@code // FORGEX_DEPENDENCIES} line inside its {@code dependencies { }}
 * block, and the resolved plan dependencies replace that marker deterministically (sorted by
 * coordinates, scope mapped to Gradle configurations). Only the marker block is touched — the rest
 * of the build file is preserved verbatim.
 */
public final class GradleBuildSupport {

    static final String MARKER = "// FORGEX_DEPENDENCIES";

    private GradleBuildSupport() {}

    public static byte[] injectDependencies(byte[] buildFile, List<Resolver.PlanDependency> dependencies) {
        String text = new String(buildFile, StandardCharsets.UTF_8);
        String[] lines = text.split("\n", -1);
        int markerIndex = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().equals(MARKER)) {
                if (markerIndex >= 0) {
                    throw GenerationException.blocked(
                            "GRADLE_MERGE_FAILED",
                            "The Gradle build file contains the dependency marker more than once.",
                            "Keep a single // FORGEX_DEPENDENCIES marker inside the dependencies block.");
                }
                markerIndex = i;
            }
        }
        if (markerIndex < 0) {
            throw GenerationException.blocked(
                    "GRADLE_MERGE_FAILED",
                    "The Gradle build file has no // FORGEX_DEPENDENCIES marker.",
                    "Add the marker line inside the dependencies { } block of the template build file.");
        }
        String indent = lines[markerIndex].substring(0, lines[markerIndex].indexOf("// FORGEX_DEPENDENCIES"));
        List<Resolver.PlanDependency> sorted = new ArrayList<>(dependencies);
        sorted.sort(Comparator.comparing(Resolver.PlanDependency::groupId)
                .thenComparing(Resolver.PlanDependency::artifactId)
                .thenComparing(Resolver.PlanDependency::version));

        var insert = new StringBuilder();
        for (Resolver.PlanDependency dependency : sorted) {
            String configuration = gradleConfiguration(dependency.scope());
            String coordinates = dependency.classifier() == null
                    ? dependency.groupId() + ":" + dependency.artifactId() + ":" + dependency.version()
                    : dependency.groupId() + ":" + dependency.artifactId() + ":" + dependency.version() + ":"
                            + dependency.classifier();
            if (dependency.exclusions() == null || dependency.exclusions().isEmpty()) {
                insert.append(indent)
                        .append(configuration)
                        .append("(\"")
                        .append(coordinates)
                        .append("\")\n");
            } else {
                insert.append(indent)
                        .append(configuration)
                        .append("(\"")
                        .append(coordinates)
                        .append("\") {\n");
                dependency.exclusions().stream()
                        .sorted(Comparator.comparing(Resolver.PlanDependency.Exclusion::groupId)
                                .thenComparing(Resolver.PlanDependency.Exclusion::artifactId))
                        .forEach(exclusion -> insert.append(indent)
                                .append("    exclude group: \"")
                                .append(exclusion.groupId())
                                .append("\", module: \"")
                                .append(exclusion.artifactId())
                                .append("\"\n"));
                insert.append(indent).append("}\n");
            }
        }

        var output = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i == markerIndex) {
                output.append(insert);
            } else {
                output.append(lines[i]);
                if (i < lines.length - 1) {
                    output.append('\n');
                }
            }
        }
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Maven scope → Gradle configuration. BOM imports have no direct Gradle equivalent. */
    private static String gradleConfiguration(String scope) {
        return switch (scope == null ? "compile" : scope) {
            case "compile" -> "implementation";
            case "runtime" -> "runtimeOnly";
            case "test" -> "testImplementation";
            case "provided" -> "compileOnly";
            case "import" ->
                throw GenerationException.blocked(
                        "GRADLE_MERGE_FAILED",
                        "Gradle build files cannot import a Maven BOM through the dependency slot (ADR-021).",
                        "Use platform(...) in the template build file or select a Maven template.");
            default -> "implementation";
        };
    }
}

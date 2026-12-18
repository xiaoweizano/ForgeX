package dev.forgex.core.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.core.resolver.Resolver.PlanDependency;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Marker-based dependency merge for Gradle build files (ADR-010). */
class GradleBuildSupportTest {

    private static final byte[] BUILD_GRADLE = """
            plugins {
                id 'java'
            }

            dependencies {
                // FORGEX_DEPENDENCIES
            }
            """.getBytes(StandardCharsets.UTF_8);

    private static PlanDependency dependency(
            String groupId,
            String artifactId,
            String version,
            String scope,
            List<PlanDependency.Exclusion> exclusions) {
        return new PlanDependency(groupId, artifactId, version, scope, false, null, "jar", null, exclusions, List.of());
    }

    @Test
    void replacesMarkerWithSortedScopeMappedDependencies() {
        byte[] result = GradleBuildSupport.injectDependencies(
                BUILD_GRADLE,
                List.of(
                        dependency(
                                "org.springframework.boot", "spring-boot-starter-web", "3.5.16", "compile", List.of()),
                        dependency("org.springframework.boot", "spring-boot-starter-test", "3.5.16", "test", List.of()),
                        dependency(
                                "cn.dev33",
                                "sa-token",
                                "1.46.0",
                                "compile",
                                List.of(new PlanDependency.Exclusion("org.slf4j", "slf4j-api")))));

        String text = new String(result, StandardCharsets.UTF_8);
        assertThat(text)
                .contains("    implementation(\"cn.dev33:sa-token:1.46.0\") {\n"
                        + "        exclude group: \"org.slf4j\", module: \"slf4j-api\"\n"
                        + "    }\n")
                .contains("    implementation(\"org.springframework.boot:spring-boot-starter-web:3.5.16\")")
                .contains("    testImplementation(\"org.springframework.boot:spring-boot-starter-test:3.5.16\")")
                .doesNotContain("FORGEX_DEPENDENCIES")
                // Sorted by groupId then artifactId; the rest of the build file is preserved.
                .startsWith("plugins {\n    id 'java'\n}");
        assertThat(text.indexOf("cn.dev33")).isLessThan(text.indexOf("spring-boot-starter-test"));
    }

    @Test
    void mapsScopesToGradleConfigurations() {
        byte[] result = GradleBuildSupport.injectDependencies(
                BUILD_GRADLE,
                List.of(
                        dependency("g", "runtime-lib", "1", "runtime", List.of()),
                        dependency("g", "compile-only-lib", "1", "provided", List.of())));
        String text = new String(result, StandardCharsets.UTF_8);
        assertThat(text).contains("runtimeOnly(\"g:runtime-lib:1\")").contains("compileOnly(\"g:compile-only-lib:1\")");
    }

    @Test
    void outputIsDeterministic() {
        var dependencies = List.of(
                dependency("b", "b", "2", "compile", List.of()), dependency("a", "a", "1", "compile", List.of()));
        byte[] first = GradleBuildSupport.injectDependencies(BUILD_GRADLE, dependencies);
        byte[] second = GradleBuildSupport.injectDependencies(BUILD_GRADLE, dependencies);
        assertThat(first).isEqualTo(second);
    }

    @Test
    void rejectsMissingOrDuplicateMarkerAndBomImports() {
        assertThatThrownBy(() -> GradleBuildSupport.injectDependencies(
                        "plugins {}".getBytes(StandardCharsets.UTF_8),
                        List.of(dependency("a", "b", "1", "compile", List.of()))))
                .isInstanceOf(GenerationException.class)
                .hasMessageContaining("no // FORGEX_DEPENDENCIES marker");

        byte[] duplicate = """
                dependencies {
                    // FORGEX_DEPENDENCIES
                    // FORGEX_DEPENDENCIES
                }
                """.getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> GradleBuildSupport.injectDependencies(
                        duplicate, List.of(dependency("a", "b", "1", "compile", List.of()))))
                .isInstanceOf(GenerationException.class)
                .hasMessageContaining("more than once");

        assertThatThrownBy(() -> GradleBuildSupport.injectDependencies(
                        BUILD_GRADLE, List.of(dependency("a", "bom", "1", "import", List.of()))))
                .isInstanceOf(GenerationException.class)
                .hasMessageContaining("BOM");
    }
}

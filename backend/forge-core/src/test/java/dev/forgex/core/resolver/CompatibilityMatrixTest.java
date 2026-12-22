package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** V2.1 organization compatibility matrix: setting parsing and bound checks. */
class CompatibilityMatrixTest {

    @Test
    void disabledMatrixAllowsEverything() {
        CompatibilityMatrix matrix = CompatibilityMatrix.disabled();

        assertThat(matrix.enabled()).isFalse();
        assertThat(matrix.javaAllowed("21")).isTrue();
        assertThat(matrix.buildSystemAllowed("maven")).isTrue();
        assertThat(matrix.dependencyVersionAllowed("spring-boot-starter-web", "9.9.9"))
                .isTrue();
    }

    @Test
    void parsesJavaBuildSystemAndDependencyBounds() {
        CompatibilityMatrix matrix = CompatibilityMatrix.parse(Map.of(
                CompatibilityMatrix.JAVA_KEY,
                "21, 17 ,21",
                CompatibilityMatrix.BUILD_SYSTEMS_KEY,
                "Maven,gradle,maven,bazel",
                CompatibilityMatrix.DEPENDENCY_PREFIX + "spring-boot-starter-web",
                "3.5.x",
                CompatibilityMatrix.DEPENDENCY_PREFIX + "caffeine",
                "^3.0.0",
                "unrelated.key",
                "ignored"));

        assertThat(matrix.enabled()).isTrue();
        assertThat(matrix.allowedJava()).containsExactly("21", "17");
        assertThat(matrix.allowedBuildSystems()).containsExactly("maven", "gradle");
        assertThat(matrix.dependencyRanges())
                .containsEntry("spring-boot-starter-web", "3.5.x")
                .containsEntry("caffeine", "^3.0.0");
    }

    @Test
    void javaAndBuildSystemBoundsAreExactLists() {
        CompatibilityMatrix matrix = new CompatibilityMatrix(List.of("21"), List.of("maven"), Map.of(), List.of());

        assertThat(matrix.javaAllowed("21")).isTrue();
        assertThat(matrix.javaAllowed("17")).isFalse();
        assertThat(matrix.javaAllowed(null)).isFalse();
        assertThat(matrix.buildSystemAllowed("maven")).isTrue();
        assertThat(matrix.buildSystemAllowed("MAVEN")).isTrue();
        assertThat(matrix.buildSystemAllowed("gradle")).isFalse();
    }

    @Test
    void dependencyRangesUseTheResolverRangeGrammar() {
        CompatibilityMatrix matrix =
                new CompatibilityMatrix(List.of(), List.of(), Map.of("caffeine", "3.x", "exact", "1.0.0"), List.of());

        assertThat(matrix.dependencyVersionAllowed("caffeine", "3.2.4")).isTrue();
        assertThat(matrix.dependencyVersionAllowed("caffeine", "4.0.0")).isFalse();
        assertThat(matrix.dependencyVersionAllowed("exact", "1.0.0")).isTrue();
        assertThat(matrix.dependencyVersionAllowed("exact", "1.0.1")).isFalse();
        assertThat(matrix.dependencyVersionAllowed("unlisted", "7.7.7")).isTrue();
        assertThat(matrix.dependencyVersionAllowed(null, "1.0.0")).isTrue();
    }

    @Test
    void malformedStoredRangesFallBackToExactMatching() {
        CompatibilityMatrix matrix =
                new CompatibilityMatrix(List.of(), List.of(), Map.of("caffeine", "not a range"), List.of());

        assertThat(matrix.dependencyVersionAllowed("caffeine", "not a range")).isTrue();
        assertThat(matrix.dependencyVersionAllowed("caffeine", "3.2.4")).isFalse();
    }

    @Test
    void blockedFamiliesParseFromSettingsAndGateLookups() {
        CompatibilityMatrix matrix = CompatibilityMatrix.parse(java.util.Map.of(
                CompatibilityMatrix.FAMILY_PREFIX + "kotlin-gradle-service" + CompatibilityMatrix.FAMILY_SUFFIX,
                "true",
                CompatibilityMatrix.FAMILY_PREFIX + "java-basic" + CompatibilityMatrix.FAMILY_SUFFIX,
                "false",
                "unrelated.key",
                "true"));

        assertThat(matrix.blockedFamilies()).containsExactly("kotlin-gradle-service");
        assertThat(matrix.familyBlocked("kotlin-gradle-service")).isTrue();
        assertThat(matrix.familyBlocked("java-basic")).isFalse();
        assertThat(matrix.familyBlocked(null)).isFalse();
        assertThat(matrix.enabled()).isTrue();
        assertThat(CompatibilityMatrix.disabled().familyBlocked("kotlin-gradle-service"))
                .isFalse();
    }
}

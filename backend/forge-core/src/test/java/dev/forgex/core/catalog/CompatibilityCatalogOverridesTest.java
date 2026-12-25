package dev.forgex.core.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** Organization-level artifact version overrides applied on top of the compatibility catalog. */
class CompatibilityCatalogOverridesTest {

    @Test
    void parsesOnlyWellFormedOverrideSettings() {
        Map<String, String> parsed = CompatibilityCatalogOverrides.parse(Map.of(
                "catalog.artifact.spring-boot-starter-web.version", " 3.5.17 ",
                "catalog.artifact.unknown.format", "x",
                "catalog.artifact.spring-boot-starter-web.other", "1",
                "some.other.setting", "v"));
        assertThat(parsed).containsExactly(Map.entry("spring-boot-starter-web", "3.5.17"));
    }

    @Test
    void appliesOverridesToCataloguedArtifactsOnly() {
        CompatibilityCatalog.ArtifactPin web = new CompatibilityCatalog.ArtifactPin(
                "spring-boot-starter-web",
                "org.springframework.boot",
                "spring-boot-starter-web",
                "3.5.16",
                "dependency",
                "both",
                "Apache-2.0");
        CompatibilityCatalog catalog = new CompatibilityCatalog(
                "2026.12.2",
                "2026-12-18",
                "1.6.0",
                "1",
                "21",
                java.util.List.of(),
                java.util.List.of(),
                java.util.List.of(),
                java.util.List.of(),
                Map.of("spring-boot-starter-web", web),
                Map.of(),
                Map.of());

        CompatibilityCatalog overridden = CompatibilityCatalogOverrides.apply(
                catalog,
                Map.of(
                        "catalog.artifact.spring-boot-starter-web.version", "3.5.17",
                        "catalog.artifact.not-in-catalog.version", "9.9.9"));

        assertThat(overridden.artifact("spring-boot-starter-web").orElseThrow().version())
                .isEqualTo("3.5.17");
        assertThat(overridden.artifact("not-in-catalog")).isEmpty();
        assertThat(overridden.catalogVersion()).isEqualTo("2026.12.2");
    }

    @Test
    void leavesTheCatalogUntouchedWithoutOverrides() {
        CompatibilityCatalog.ArtifactPin web = new CompatibilityCatalog.ArtifactPin(
                "spring-boot-starter-web",
                "org.springframework.boot",
                "spring-boot-starter-web",
                "3.5.16",
                "dependency",
                "both",
                "Apache-2.0");
        CompatibilityCatalog catalog = new CompatibilityCatalog(
                "2026.12.2",
                "2026-12-18",
                "1.6.0",
                "1",
                "21",
                java.util.List.of(),
                java.util.List.of(),
                java.util.List.of(),
                java.util.List.of(),
                Map.of("spring-boot-starter-web", web),
                Map.of(),
                Map.of());

        assertThat(CompatibilityCatalogOverrides.apply(catalog, Map.of())).isSameAs(catalog);
        assertThat(CompatibilityCatalogOverrides.apply(
                        catalog, Map.of("catalog.artifact.spring-boot-starter-web.version", "3.5.16")))
                .isSameAs(catalog);
    }
}

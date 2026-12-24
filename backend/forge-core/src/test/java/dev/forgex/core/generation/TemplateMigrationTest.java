package dev.forgex.core.generation;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.packages.Json;
import org.junit.jupiter.api.Test;

/** Declarative advisory template migration recipes (V3.3, ADR-047). */
class TemplateMigrationTest {

    private static final String MANIFEST = """
        {
          "migrations": [
            {
              "from": ">=1.0.0 <2.0.0",
              "to": ">=2.0.0 <3.0.0",
              "notes": "Configuration moved.",
              "renamedFiles": [
                {"from": "src/main/resources/application.properties",
                 "to": "src/main/resources/application.yml"}
              ],
              "removedFiles": ["config/legacy.yaml"],
              "newParameters": [{"name": "serverPort", "description": "HTTP port."}]
            },
            {"from": "2.x", "to": "3.x", "notes": "Major bump."},
            {"from": "not-a-range", "to": "2.0.0", "notes": "Ignored malformed range."}
          ]
        }
        """;

    @Test
    void surfacesRecipesWhenTheUpgradeCrossesTheirVersionRanges() {
        var migrations = TemplateMigration.applicable(Json.parseJson(MANIFEST), "1.0.0", "2.0.0");

        assertThat(migrations).hasSize(1);
        TemplateMigration migration = migrations.get(0);
        assertThat(migration.fromRange()).isEqualTo(">=1.0.0 <2.0.0");
        assertThat(migration.toRange()).isEqualTo(">=2.0.0 <3.0.0");
        assertThat(migration.notes()).isEqualTo("Configuration moved.");
        assertThat(migration.renamedFiles())
                .containsExactly(new TemplateMigration.RenamedFile(
                        "src/main/resources/application.properties", "src/main/resources/application.yml"));
        assertThat(migration.removedFiles()).containsExactly("config/legacy.yaml");
        assertThat(migration.newParameters())
                .containsExactly(new TemplateMigration.NewParameter("serverPort", "HTTP port."));
    }

    @Test
    void ignoresRecipesWhenTheVersionDidNotChangeOrDoesNotMatch() {
        assertThat(TemplateMigration.applicable(Json.parseJson(MANIFEST), "1.0.0", "1.0.0"))
                .isEmpty();
        assertThat(TemplateMigration.applicable(Json.parseJson(MANIFEST), "1.0.0", "1.5.0"))
                .isEmpty();
        assertThat(TemplateMigration.applicable(Json.parseJson(MANIFEST), "2.0.0", "2.1.0"))
                .isEmpty();
    }

    @Test
    void matchesWildcardRangesAndToleratesMalformedRanges() {
        var migrations = TemplateMigration.applicable(Json.parseJson(MANIFEST), "2.0.0", "3.0.0");
        assertThat(migrations).extracting(TemplateMigration::notes).containsExactly("Major bump.");

        assertThat(TemplateMigration.applicable(Json.parseJson(MANIFEST), "not-a-range", "2.0.0"))
                .isEmpty();
        assertThat(TemplateMigration.applicable(null, "1.0.0", "2.0.0")).isEmpty();
        assertThat(TemplateMigration.applicable(Json.parseJson(MANIFEST), null, "2.0.0"))
                .isEmpty();
    }
}

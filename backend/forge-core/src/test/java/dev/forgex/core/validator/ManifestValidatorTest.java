package dev.forgex.core.validator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.packages.PackageType;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ManifestValidatorTest {

    private static final String CONFIG_SCHEMA = "{\"type\":\"object\"}";
    private static final String PARAMETERS_SCHEMA = "{\"type\":\"object\"}";

    private final ManifestValidator validator = new ManifestValidator();

    @Test
    void acceptsValidProviderManifest() {
        Map<String, byte[]> contents = baseProviderContents(providerManifest("a.yml"), CONFIG_SCHEMA);

        ManifestValidationResult result = validator.validate(
                PackageType.PROVIDER, providerManifest("a.yml").getBytes(), contents);

        assertThat(result.hasErrors()).isFalse();
        assertThat(result.manifest()).isNotNull();
    }

    @Test
    void rejectsDuplicateCapabilitiesAndRequirements() {
        String manifest = providerManifest("a.yml")
                .replace(
                        "  - id: authentication\n    level: implementation\n    selection: primary\n"
                                + "    features: [token-validation]\n",
                        "  - id: authentication\n    level: implementation\n    selection: primary\n"
                                + "    features: [token-validation]\n"
                                + "  - id: authentication\n    level: implementation\n    selection: primary\n"
                                + "    features: [token-validation]\n")
                .replace("  - capability: web\n", "  - capability: web\n  - capability: web\n");
        Map<String, byte[]> contents = baseProviderContents(manifest, CONFIG_SCHEMA);

        ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("DUPLICATE_CAPABILITY", "DUPLICATE_REQUIREMENT");
    }

    @Test
    void rejectsContributionSourcesOutsideTemplateRoot() {
        String manifest = providerManifest("../outside.yml");
        Map<String, byte[]> contents = baseProviderContents(manifest, CONFIG_SCHEMA);

        ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("SOURCE_OUTSIDE_TEMPLATE_ROOT");
    }

    @Test
    void rejectsMissingContributionSource() {
        String manifest = providerManifest("missing.yml");
        Map<String, byte[]> contents = baseProviderContents(manifest, CONFIG_SCHEMA);

        ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("MANIFEST_REFERENCE_MISSING");
    }

    @Test
    void rejectsInvalidOrMissingConfigurationSchema() {
        String manifest = providerManifest("a.yml");
        Map<String, byte[]> contents = baseProviderContents(manifest, "just text");

        ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("CONFIG_SCHEMA_INVALID");

        Map<String, byte[]> missing = baseProviderContents(manifest, CONFIG_SCHEMA);
        missing.remove("schemas/configuration.schema.json");
        ManifestValidationResult missingResult = validator.validate(PackageType.PROVIDER, manifest.getBytes(), missing);

        assertThat(missingResult.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("CONFIG_SCHEMA_MISSING");
    }

    @Test
    void rejectsManifestSchemaViolations() {
        String manifest = providerManifest("a.yml").replace("id: org.example.provider\n", "");
        Map<String, byte[]> contents = baseProviderContents(manifest, CONFIG_SCHEMA);

        ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("MANIFEST_SCHEMA_INVALID");
    }

    @Test
    void suggestsConcreteRemediationForMissingRequiredFields() {
        String manifest = providerManifest("a.yml").replace("version: 1.0.0\n", "");
        Map<String, byte[]> contents = baseProviderContents(manifest, CONFIG_SCHEMA);

        ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .filteredOn(d -> d.code().equals("MANIFEST_SCHEMA_INVALID")
                        && d.message().contains("version"))
                .first()
                .satisfies(d -> assertThat(d.remediation()).contains("SemVer 2.0.0"));
    }

    @Test
    void suggestsSpellingFixesForUnknownTopLevelFields() {
        String manifest = providerManifest("a.yml").replace("compatibility:", "capabilitiez:\ncompatibility:");
        Map<String, byte[]> contents = baseProviderContents(manifest, CONFIG_SCHEMA);

        ManifestValidationResult result = validator.validate(PackageType.PROVIDER, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .filteredOn(d -> d.remediation() != null && d.remediation().contains("Did you mean"))
                .first()
                .satisfies(d -> assertThat(d.remediation()).contains("'capabilities'"));
    }

    @Test
    void acceptsValidTemplateManifest() {
        String manifest = templateManifest(false, false, false);
        Map<String, byte[]> contents = templateContents(manifest);

        ManifestValidationResult result = validator.validate(PackageType.TEMPLATE, manifest.getBytes(), contents);

        assertThat(result.hasErrors()).isFalse();
    }

    @Test
    void rejectsDuplicateSlotTargetsAndFlagsGradle() {
        String manifest = templateManifest(true, true, false);
        Map<String, byte[]> contents = templateContents(manifest);

        ManifestValidationResult result = validator.validate(PackageType.TEMPLATE, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("SLOT_TARGET_DUPLICATE");
        assertThat(result.report().diagnostics())
                .filteredOn(d -> d.code().equals("GRADLE_DECLARED") && d.severity() == ValidationSeverity.WARNING)
                .isNotEmpty();
    }

    @Test
    void rejectsMissingTemplateFixtures() {
        String manifest = templateManifest(false, false, true);
        Map<String, byte[]> contents = templateContents(manifest);

        ManifestValidationResult result = validator.validate(PackageType.TEMPLATE, manifest.getBytes(), contents);

        assertThat(result.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("FIXTURE_MISSING");
    }

    private static String providerManifest(String contributionTarget) {
        return "schemaVersion: \"1\"\n"
                + "id: org.example.provider\n"
                + "name: Example Provider\n"
                + "version: 1.0.0\n"
                + "description: Example provider used by validator tests.\n"
                + "category: identity\n"
                + "maintainers:\n  - name: Test\n"
                + "license: Apache-2.0\n"
                + "capabilities:\n"
                + "  - id: authentication\n    level: implementation\n    selection: primary\n"
                + "    features: [token-validation]\n"
                + "requires:\n  - capability: web\n"
                + "compatibility:\n  java: [\"21\"]\n  buildTools:\n    - id: maven\n      versions: [\"3.9.x\"]\n"
                + "configurationSchema: schemas/configuration.schema.json\n"
                + "generation:\n  templateRoot: templates\n  contributions:\n"
                + "    - slot: application-config\n      source: templates/config/"
                + contributionTarget
                + "\n      strategy: structured-merge\n"
                + "minimumForgeXVersion: \">=0.1.0 <1.0.0\"\n";
    }

    private static Map<String, byte[]> baseProviderContents(String manifest, String configSchema) {
        Map<String, byte[]> contents = new HashMap<>();
        contents.put("provider.yaml", manifest.getBytes());
        contents.put("templates/config/a.yml", "key: value\n".getBytes());
        contents.put("schemas/configuration.schema.json", configSchema.getBytes());
        return contents;
    }

    private static String templateManifest(
            boolean duplicateSlotTarget, boolean withGradle, boolean withMissingFixture) {
        String buildSystems = withGradle ? "[maven, gradle]" : "[maven]";
        StringBuilder manifest = new StringBuilder();
        manifest.append("schemaVersion: \"1\"\n");
        manifest.append("id: org.example.template\n");
        manifest.append("name: Example Template\n");
        manifest.append("version: 1.0.0\n");
        manifest.append("description: Example template used by validator tests.\n");
        manifest.append("license: Apache-2.0\n");
        manifest.append("maintainers:\n  - name: Test\n");
        manifest.append("projectKind: spring-boot-web\n");
        manifest.append("buildSystems: ").append(buildSystems).append('\n');
        manifest.append("parametersSchema: schemas/parameters.schema.json\n");
        manifest.append("files:\n");
        manifest.append("  - source: files/pom.xml.ftl\n    target: pom.xml\n    strategy: create\n");
        manifest.append("slots:\n");
        manifest.append("  - id: dependencies\n    kind: maven-dependencies\n    target: pom.xml\n"
                + "    merge: structured-merge\n");
        if (duplicateSlotTarget) {
            manifest.append("  - id: application-config\n    kind: config-yaml\n    target: pom.xml\n"
                    + "    merge: structured-merge\n");
        }
        if (withMissingFixture) {
            manifest.append(
                    "tests:\n  fixtureParameters: tests/missing.yaml\n  expectedTree: tests/missing-tree.yaml\n");
        }
        manifest.append(
                "compatibility:\n  java: [\"21\"]\n  buildTools:\n    - id: maven\n      versions: [\"3.9.x\"]\n");
        manifest.append("minimumForgeXVersion: \">=0.1.0 <1.0.0\"\n");
        return manifest.toString();
    }

    private static Map<String, byte[]> templateContents(String manifest) {
        Map<String, byte[]> contents = new HashMap<>();
        contents.put("template.yaml", manifest.getBytes());
        contents.put("files/pom.xml.ftl", "<project/>".getBytes());
        contents.put("schemas/parameters.schema.json", PARAMETERS_SCHEMA.getBytes());
        return contents;
    }
}

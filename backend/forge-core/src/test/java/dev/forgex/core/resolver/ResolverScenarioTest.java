package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TemplatePackageRecord;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Resolver conformance scenarios from {@code specs/RESOLVER_RULES.md} and the fixtures in
 * {@code examples/conflicts/}. Uses in-memory repositories and the bundled catalogs.
 */
class ResolverScenarioTest {

    private static final Instant NOW = Instant.parse("2026-12-07T00:00:00Z");

    private Map<String, List<TemplatePackageRecord>> templates;
    private Map<String, List<ProviderPackageRecord>> providers;
    private Resolver resolver;

    @BeforeEach
    void setUp() {
        templates = new HashMap<>();
        providers = new HashMap<>();
        resolver = new Resolver(
                new InMemoryTemplates(),
                new InMemoryProviders(),
                new InMemoryCapabilities(),
                new InMemoryCompatibility(),
                new dev.forgex.common.id.UlidIdGenerator(),
                Clock.fixed(NOW, ZoneOffset.UTC),
                "0.1.0-SNAPSHOT");
    }

    @Test
    void webPlusSaTokenResolvesWithBaselineFeatureGapWarning() {
        installTemplate(exampleTemplateManifest());
        installProvider(exampleProviderManifest("1.0.0"));

        ResolutionOutcome outcome = resolver.resolve(spec("1.0.0"), false);

        assertThat(outcome.status()).isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();
        assertThat(outcome.template().packageId()).isEqualTo("org.forgex.template.spring-boot-web");
        assertThat(codes(outcome)).contains("CAPABILITY_FEATURE_GAP", "COMPATIBILITY_UNVERIFIED");
        assertThat(codes(outcome)).doesNotContain("CAPABILITY_MULTIPLE_PRIMARY");

        // Dependencies resolved from the compatibility catalog.
        List<String> coordinates = outcome.dependencies().stream()
                .map(dependency -> dependency.groupId() + ":" + dependency.artifactId() + ":" + dependency.version())
                .toList();
        assertThat(coordinates)
                .contains(
                        "org.springframework.boot:spring-boot-starter-web:3.5.16",
                        "cn.dev33:sa-token-spring-boot3-starter:1.46.0");

        // Plan hash present and stable across runs (planId/createdAt excluded).
        String firstHash = outcome.plan().path("planHash").asText();
        ResolutionOutcome secondRun = resolver.resolve(spec("1.0.0"), false);
        assertThat(secondRun.plan().path("planHash").asText()).isEqualTo(firstHash);
        assertThat(firstHash).matches("^[a-f0-9]{64}$");
    }

    @Test
    void dualPrimaryAuthenticationIsBlocked() {
        installTemplate(exampleTemplateManifest());
        installProvider(exampleProviderManifest("1.0.0"));

        ProjectSpec spec = new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "conflicting-auth",
                "Conflicting Auth",
                null,
                "com.acme.conflictingauth",
                "0.1.0-SNAPSHOT",
                "21",
                "maven",
                null,
                List.of(
                        new ProjectSpec.CapabilitySelection(
                                "authentication", "primary", "org.forgex.auth.sa-token", "1.0.0", emptyNode()),
                        new ProjectSpec.CapabilitySelection(
                                "authentication", "primary", "org.forgex.auth.spring-security", "1.0.0", emptyNode())),
                emptyNode(),
                null,
                true,
                List.of());

        ResolutionOutcome outcome = resolver.resolve(spec, false);

        assertThat(outcome.status()).isEqualTo("blocked");
        assertThat(outcome.plan()).isNull();
        assertThat(codes(outcome)).contains("CAPABILITY_MULTIPLE_PRIMARY");
        // Template itself missing must not mask the primary conflict.
    }

    @Test
    void gradleRequiresATemplateThatDeclaresIt() {
        installTemplate(exampleTemplateManifest());
        installProvider(exampleProviderManifest("1.0.0"));

        // ADR-010: a Gradle catalog combination exists, so Gradle is no longer globally blocked —
        // the Maven-only template is rejected by the build-system/template match instead.
        ResolutionOutcome outcome = resolver.resolve(specWithBuildSystem("gradle"), false);

        assertThat(outcome.isBlocked()).isTrue();
        assertThat(codes(outcome)).contains("BUILD_SYSTEM_MISMATCH");
    }

    @Test
    void planBuildVerificationComesFromTheCatalogProjectFamily() {
        // Maven family: the catalog's buildVerification block emits the legacy command, proving
        // the catalog-driven path is behavior-neutral for existing families (ADR-044).
        installTemplate(exampleTemplateManifest());
        installProvider(exampleProviderManifest("1.0.0"));

        ResolutionOutcome maven = resolver.resolve(spec("1.0.0"), false);

        assertThat(maven.plan().path("build").path("system").asText()).isEqualTo("maven");
        assertThat(buildCommand(maven)).containsExactly("mvn", "-B", "verify");

        // Gradle family: the family's catalog block drives the emitted build system and command.
        providers.clear();
        templates.clear();
        installTemplate(exampleTemplateManifest()
                .replace("\"projectKind\": \"spring-boot-web\"", "\"projectKind\": \"spring-boot-web-gradle\"")
                .replace("\"buildSystems\": [\"maven\"]", "\"buildSystems\": [\"gradle\"]"));
        installProvider(exampleProviderManifest("1.0.0")
                .replace(
                        "\"buildTools\": [{\"id\": \"maven\", \"versions\": [\"3.9.x\"]}]",
                        "\"buildTools\": [{\"id\": \"gradle\", \"versions\": [\"8.x\"]}]"));

        ResolutionOutcome gradle = resolver.resolve(specWithBuildSystem("gradle"), false);

        assertThat(gradle.isBlocked()).isFalse();
        assertThat(gradle.plan()).isNotNull();
        assertThat(gradle.plan().path("build").path("system").asText()).isEqualTo("gradle");
        assertThat(buildCommand(gradle)).containsExactly("gradle", "build");
    }

    @Test
    void providerProjectFamilyMismatchIsBlocked() {
        // A provider scoped to the spring-boot-web family matches the same-family template.
        installTemplate(exampleTemplateManifest());
        installProvider(exampleProviderManifest("1.0.0")
                .replace(
                        "\"compatibility\": {",
                        "\"compatibility\": {\n                \"projectFamilies\": [\"spring-boot-web\"],"));

        ResolutionOutcome matching = resolver.resolve(spec("1.0.0"), false);
        assertThat(matching.isBlocked()).isFalse();
        assertThat(codes(matching)).doesNotContain("PROVIDER_FAMILY_MISMATCH");

        // The same provider against a Kotlin-family template blocks with a clear diagnostic
        // instead of silently generating JVM-web code into a different language (ADR-044).
        providers.clear();
        templates.clear();
        installTemplate(exampleTemplateManifest()
                .replace("\"projectKind\": \"spring-boot-web\"", "\"projectKind\": \"kotlin-gradle-service\""));
        installProvider(exampleProviderManifest("1.0.0")
                .replace(
                        "\"compatibility\": {",
                        "\"compatibility\": {\n                \"projectFamilies\": [\"spring-boot-web\"],"));

        ResolutionOutcome mismatch = resolver.resolve(spec("1.0.0"), false);

        assertThat(mismatch.isBlocked()).isTrue();
        assertThat(codes(mismatch)).contains("PROVIDER_FAMILY_MISMATCH");
        assertThat(mismatch.diagnostics().toString())
                .contains("kotlin-gradle-service")
                .contains("[spring-boot-web]");
    }

    private static List<String> buildCommand(ResolutionOutcome outcome) {
        List<String> command = new ArrayList<>();
        outcome.plan().path("build").path("command").forEach(node -> command.add(node.asText()));
        return command;
    }

    @Test
    void organizationMatrixCanBlockWholeProjectFamilies() {
        installTemplate(exampleTemplateManifest());
        installProvider(exampleProviderManifest("1.0.0"));

        Resolver gated = new Resolver(
                new InMemoryTemplates(),
                new InMemoryProviders(),
                new InMemoryCapabilities(),
                new InMemoryCompatibility(),
                new dev.forgex.common.id.UlidIdGenerator(),
                Clock.fixed(NOW, ZoneOffset.UTC),
                "0.1.0-SNAPSHOT",
                Map::of,
                PackagePolicy::disabled,
                () -> CompatibilityMatrix.parse(java.util.Map.of(
                        CompatibilityMatrix.FAMILY_PREFIX + "spring-boot-web" + CompatibilityMatrix.FAMILY_SUFFIX,
                        "true")));

        // The same resolution succeeds without the family gate.
        assertThat(resolver.resolve(spec("1.0.0"), false).isBlocked()).isFalse();

        ResolutionOutcome outcome = gated.resolve(spec("1.0.0"), false);

        assertThat(outcome.isBlocked()).isTrue();
        assertThat(codes(outcome)).contains(CompatibilityMatrix.ORG_PROJECT_FAMILY_NOT_ALLOWED);
        assertThat(outcome.diagnostics().toString()).contains("spring-boot-web");
    }

    @Test
    void unknownCapabilityIsBlocked() {
        installTemplate(exampleTemplateManifest());

        ProjectSpec spec = new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "unknown-cap",
                "Unknown Cap",
                null,
                "com.acme.unknowncap",
                "0.1.0-SNAPSHOT",
                "21",
                "maven",
                null,
                List.of(new ProjectSpec.CapabilitySelection(
                        "does-not-exist", "primary", "org.example.provider", "1.0.0", emptyNode())),
                emptyNode(),
                null,
                true,
                List.of());

        assertThat(codes(resolver.resolve(spec, false))).contains("CAPABILITY_UNKNOWN");
    }

    @Test
    void acknowledgedWarningsAppearInThePlan() {
        installTemplate(exampleTemplateManifest());
        installProvider(exampleProviderManifest("1.0.0"));

        ProjectSpec spec = new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "acked-demo",
                "Acked Demo",
                null,
                "com.acme.acked",
                "0.1.0-SNAPSHOT",
                "21",
                "maven",
                null,
                List.of(new ProjectSpec.CapabilitySelection(
                        "authentication", "primary", "org.forgex.auth.sa-token", "1.0.0", emptyNode())),
                emptyNode(),
                null,
                true,
                List.of("CAPABILITY_FEATURE_GAP"));

        ResolutionOutcome outcome = resolver.resolve(spec, false);

        assertThat(outcome.plan().path("acknowledgedWarnings").toString()).contains("CAPABILITY_FEATURE_GAP");
    }

    // ------------------------------------------------------------------ fixtures

    private static ProjectSpec spec(String providerRange) {
        return specWithCapabilities(List.of(new ProjectSpec.CapabilitySelection(
                "authentication", "primary", "org.forgex.auth.sa-token", providerRange, emptyNode())));
    }

    private static ProjectSpec specWithCapabilities(List<ProjectSpec.CapabilitySelection> capabilities) {
        return new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "demo-service",
                "Demo Service",
                "Reference fixture.",
                "com.acme.demo",
                "0.1.0-SNAPSHOT",
                "21",
                "maven",
                null,
                capabilities,
                emptyNode(),
                null,
                true,
                List.of());
    }

    private static ProjectSpec specWithBuildSystem(String buildSystem) {
        return new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "gradle-demo",
                "Gradle Demo",
                null,
                "com.acme.gradledemo",
                "0.1.0-SNAPSHOT",
                "21",
                buildSystem,
                null,
                List.of(new ProjectSpec.CapabilitySelection(
                        "authentication", "primary", "org.forgex.auth.sa-token", "1.0.0", emptyNode())),
                emptyNode(),
                null,
                true,
                List.of());
    }

    private static JsonNode emptyNode() {
        return Json.mapper().createObjectNode();
    }

    private static String exampleTemplateManifest() {
        return """
            {
              "schemaVersion": "1",
              "id": "org.forgex.template.spring-boot-web",
              "name": "Spring Boot Web",
              "version": "1.0.0",
              "description": "Baseline Spring Boot web template.",
              "license": "Apache-2.0",
              "projectKind": "spring-boot-web",
              "buildSystems": ["maven"],
              "providesCapabilities": ["web"],
              "requiredCapabilities": [],
              "parametersSchema": "schemas/parameters.schema.json",
              "dependencies": [
                {"groupId": "org.springframework.boot", "artifactId": "spring-boot-starter-web", "versionRef": "spring-boot-starter-web"},
                {"groupId": "org.springframework.boot", "artifactId": "spring-boot-starter-test", "versionRef": "spring-boot-starter-test", "scope": "test"}
              ],
              "files": [
                {"source": "files/pom.xml.ftl", "target": "pom.xml", "strategy": "create"},
                {"source": "files/src/main/java/Application.java.ftl", "target": "src/main/java/${packagePath}/Application.java", "strategy": "create"}
              ],
              "slots": [
                {"id": "dependencies", "kind": "maven-dependencies", "target": "pom.xml", "merge": "structured-merge"},
                {"id": "application-config", "kind": "config-yaml", "target": "src/main/resources/application.yml", "merge": "structured-merge"},
                {"id": "source", "kind": "files", "targetRoot": "src/main/java", "merge": "create"},
                {"id": "documentation", "kind": "documentation", "target": "README.md", "merge": "append-block"}
              ],
              "compatibility": {"java": ["21"], "buildTools": [{"id": "maven", "versions": ["3.9.x"]}]},
              "minimumForgeXVersion": ">=0.1.0 <1.0.0"
            }
            """;
    }

    private static String exampleProviderManifest(String version) {
        return """
            {
              "schemaVersion": "1",
              "id": "org.forgex.auth.sa-token",
              "name": "Sa-Token Authentication",
              "version": "%s",
              "description": "Example Sa-Token provider.",
              "category": "identity",
              "license": "Apache-2.0",
              "capabilities": [
                {"id": "authentication", "level": "implementation", "selection": "primary",
                 "features": ["token-validation", "session-management"], "configurationRequired": true}
              ],
              "requires": [{"capability": "web", "reason": "Token interception requires Spring MVC."}],
              "dependencies": [
                {"groupId": "cn.dev33", "artifactId": "sa-token-spring-boot3-starter", "versionRef": "sa-token"}
              ],
              "compatibility": {
                "java": ["21"],
                "springBoot": ["3.5.x"],
                "buildTools": [{"id": "maven", "versions": ["3.9.x"]}],
                "templates": [{"id": "org.forgex.template.spring-boot-web", "versions": [">=1.0.0 <2.0.0"]}]
              },
              "configurationSchema": "schemas/configuration.schema.json",
              "generation": {
                "templateRoot": "templates",
                "requiresSlots": ["dependencies", "application-config", "source", "documentation"],
                "contributions": [
                  {"slot": "application-config", "source": "templates/config/sa-token.yml.ftl", "strategy": "structured-merge"},
                  {"slot": "source", "source": "templates/source/SaTokenAuthenticationConfig.java.ftl", "target": "${packagePath}/auth/SaTokenAuthenticationConfig.java", "strategy": "create"},
                  {"slot": "documentation", "source": "templates/documentation/README.snippet.md.ftl", "strategy": "append-block"}
                ]
              },
              "minimumForgeXVersion": ">=0.1.0 <1.0.0"
            }
            """.formatted(version);
    }

    private void installTemplate(String manifest) {
        JsonNode node = Json.parseJson(manifest);
        String id = node.path("id").asText();
        String version = node.path("version").asText();
        templates
                .computeIfAbsent(id, key -> new ArrayList<>())
                .add(new TemplatePackageRecord(
                        "01JTEMPLATE" + id.substring(id.length() - 8) + version.replace('.', '0'),
                        id,
                        version,
                        "1",
                        node.path("name").asText(),
                        node.path("description").asText(),
                        "Apache-2.0",
                        node.path("projectKind").asText(),
                        dev.forgex.core.packages.CanonicalJson.serialize(node),
                        "a".repeat(64),
                        "templates/" + version + ".zip",
                        "a".repeat(64),
                        2048,
                        10,
                        ValidationStatus.VALID,
                        "{\"diagnostics\":[]}",
                        LifecycleStatus.ENABLED,
                        TrustLevel.OFFICIAL,
                        node.path("minimumForgeXVersion").asText(),
                        "system",
                        dev.forgex.core.packages.PackageVisibility.SHARED,
                        dev.forgex.core.packages.Json.toJson(new ArrayList<String>() {
                            {
                                node.path("providesCapabilities").forEach(c -> add(c.asText()));
                            }
                        }),
                        false,
                        NOW,
                        NOW));
    }

    private void installProvider(String manifest) {
        JsonNode node = Json.parseJson(manifest);
        String id = node.path("id").asText();
        String version = node.path("version").asText();
        providers
                .computeIfAbsent(id, key -> new ArrayList<>())
                .add(new ProviderPackageRecord(
                        "01JPROVIDER" + id.substring(id.length() - 8) + version.replace('.', '0'),
                        id,
                        version,
                        "1",
                        node.path("name").asText(),
                        node.path("description").asText(),
                        "Apache-2.0",
                        node.path("category").asText(),
                        dev.forgex.core.packages.CanonicalJson.serialize(node),
                        "b".repeat(64),
                        "providers/" + version + ".zip",
                        "b".repeat(64),
                        1024,
                        8,
                        ValidationStatus.VALID,
                        "{\"diagnostics\":[]}",
                        LifecycleStatus.ENABLED,
                        TrustLevel.OFFICIAL,
                        node.path("minimumForgeXVersion").asText(),
                        "system",
                        dev.forgex.core.packages.PackageVisibility.SHARED,
                        "[\"authentication\"]",
                        false,
                        NOW,
                        NOW));
    }

    private static List<String> codes(ResolutionOutcome outcome) {
        return outcome.diagnostics().stream().map(PlanDiagnostic::code).toList();
    }

    // ------------------------------------------------------------------ in-memory ports

    private final class InMemoryTemplates implements TemplatePackageRepository {
        @Override
        public Optional<TemplatePackageRecord> findByPackageIdAndVersion(String packageId, String version) {
            return templates.getOrDefault(packageId, List.of()).stream()
                    .filter(record -> record.version().equals(version))
                    .findFirst();
        }

        @Override
        public Optional<TemplatePackageRecord> findByInstanceId(String instanceId) {
            return templates.values().stream()
                    .flatMap(List::stream)
                    .filter(record -> record.instanceId().equals(instanceId))
                    .findFirst();
        }

        @Override
        public dev.forgex.core.shared.Page<String> listPackageIds(
                dev.forgex.core.shared.PageRequest request,
                String projectKind,
                String buildSystem,
                String q,
                boolean enabledOnly) {
            return dev.forgex.core.shared.Page.of(
                    new ArrayList<>(templates.keySet().stream().sorted().toList()), request, templates.size());
        }

        @Override
        public List<TemplatePackageRecord> listVersions(String packageId) {
            return templates.getOrDefault(packageId, List.of());
        }

        @Override
        public List<TemplatePackageRecord> listByInstalledBy(String installedBy) {
            return templates.values().stream()
                    .flatMap(List::stream)
                    .filter(record -> installedBy.equals(record.installedBy()))
                    .toList();
        }

        @Override
        public void updateLifecycle(String instanceId, LifecycleStatus status, TrustLevel trust, Instant at) {}

        @Override
        public void updateVisibility(
                String instanceId, dev.forgex.core.packages.PackageVisibility visibility, Instant at) {}

        @Override
        public int disableOthers(String packageId, String keepInstanceId, Instant at) {
            return 0;
        }

        @Override
        public void updateValidation(String instanceId, ValidationStatus status, String reportJson, Instant at) {}

        @Override
        public void tombstone(String instanceId, Instant at) {}
    }

    private final class InMemoryProviders implements ProviderPackageRepository {
        @Override
        public Optional<ProviderPackageRecord> findByPackageIdAndVersion(String packageId, String version) {
            return providers.getOrDefault(packageId, List.of()).stream()
                    .filter(record -> record.version().equals(version))
                    .findFirst();
        }

        @Override
        public Optional<ProviderPackageRecord> findByInstanceId(String instanceId) {
            return providers.values().stream()
                    .flatMap(List::stream)
                    .filter(record -> record.instanceId().equals(instanceId))
                    .findFirst();
        }

        @Override
        public List<ProviderPackageRecord> listEnabledByCapability(String capabilityId) {
            return providers.values().stream()
                    .flatMap(List::stream)
                    .filter(record -> record.capabilitiesJson().contains("\"" + capabilityId + "\""))
                    .toList();
        }

        @Override
        public dev.forgex.core.shared.Page<String> listPackageIds(
                dev.forgex.core.shared.PageRequest request,
                String category,
                String capability,
                String q,
                boolean enabledOnly) {
            return dev.forgex.core.shared.Page.of(
                    new ArrayList<>(providers.keySet().stream().sorted().toList()), request, providers.size());
        }

        @Override
        public List<ProviderPackageRecord> listVersions(String packageId) {
            return providers.getOrDefault(packageId, List.of());
        }

        @Override
        public List<ProviderPackageRecord> listByInstalledBy(String installedBy) {
            return providers.values().stream()
                    .flatMap(List::stream)
                    .filter(record -> installedBy.equals(record.installedBy()))
                    .toList();
        }

        @Override
        public void updateLifecycle(String instanceId, LifecycleStatus status, TrustLevel trust, Instant at) {}

        @Override
        public void updateVisibility(
                String instanceId, dev.forgex.core.packages.PackageVisibility visibility, Instant at) {}

        @Override
        public int disableOthers(String packageId, String keepInstanceId, Instant at) {
            return 0;
        }

        @Override
        public void updateValidation(String instanceId, ValidationStatus status, String reportJson, Instant at) {}

        @Override
        public void tombstone(String instanceId, Instant at) {}
    }

    private final class InMemoryCapabilities implements CapabilityDefinitionRepository {
        private final List<CapabilityDefinition> definitions = CatalogParsers.parseCapabilities(
                CatalogParsers.parseYaml(readResource("catalog/capabilities.yaml")),
                CatalogParsers.catalogVersion(CatalogParsers.parseYaml(readResource("catalog/capabilities.yaml"))));

        private static byte[] readResource(String path) {
            try (var stream = ResolverScenarioTest.class.getClassLoader().getResourceAsStream(path)) {
                if (stream == null) {
                    throw new IllegalStateException("Missing bundled catalog: " + path);
                }
                return stream.readAllBytes();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public boolean insertIfAbsent(CapabilityDefinition definition) {
            return false;
        }

        @Override
        public List<CapabilityDefinition> findAll() {
            return definitions;
        }

        @Override
        public Optional<CapabilityDefinition> findById(String id) {
            return definitions.stream()
                    .filter(definition -> definition.id().equals(id))
                    .findFirst();
        }
    }

    private final class InMemoryCompatibility implements CompatibilityCatalogRepository {
        private final CompatibilityCatalogRepository.StoredCatalog stored;

        InMemoryCompatibility() {
            byte[] content = readCompat();
            stored = new CompatibilityCatalogRepository.StoredCatalog(
                    CatalogParsers.catalogVersion(CatalogParsers.parseYaml(content)),
                    dev.forgex.core.packages.CanonicalJson.serialize(CatalogParsers.parseYaml(content)),
                    "c".repeat(64),
                    true);
        }

        private static byte[] readCompat() {
            try (var stream =
                    ResolverScenarioTest.class.getClassLoader().getResourceAsStream("catalog/compatibility.yaml")) {
                if (stream == null) {
                    throw new IllegalStateException("Missing bundled compatibility catalog");
                }
                return stream.readAllBytes();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public Optional<CompatibilityCatalogRepository.StoredCatalog> findActive() {
            return Optional.of(stored);
        }

        @Override
        public Optional<CompatibilityCatalogRepository.StoredCatalog> findByVersion(String version) {
            return Optional.of(stored);
        }

        @Override
        public boolean publish(String version, String contentJson, String sha256, long insertedAtEpochMillis) {
            return false;
        }
    }
}

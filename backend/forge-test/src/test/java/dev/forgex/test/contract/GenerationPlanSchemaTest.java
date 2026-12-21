package dev.forgex.test.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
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
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Sprint 3 conformance: a plan built from the frozen fixture inputs must validate against
 * {@code schemas/generation/generation-plan.schema.json}, and its hash must be stable.
 */
class GenerationPlanSchemaTest {

    private static Path repoRoot;
    private static Resolver resolver;
    private static ProjectSpec spec;
    private static ResolutionOutcome outcome;

    @BeforeAll
    static void setUp() {
        String configured = System.getProperty("forgex.repo.root");
        assertThat(configured)
                .as("forgex.repo.root must be set by Maven Surefire")
                .isNotBlank();
        repoRoot = Path.of(configured).toAbsolutePath().normalize();

        var templates = new HashMap<String, List<TemplatePackageRecord>>();
        var providers = new HashMap<String, List<ProviderPackageRecord>>();
        templates.put("org.forgex.template.spring-boot-web", List.of(templateRecord()));
        providers.put("org.forgex.auth.sa-token", List.of(providerRecord()));

        resolver = new Resolver(
                new FakeTemplates(templates),
                new FakeProviders(providers),
                new FakeCapabilities(),
                new FakeCompatibility(),
                new dev.forgex.common.id.UlidIdGenerator(),
                Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC),
                "0.1.0-SNAPSHOT");

        spec = new ProjectSpec(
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
                List.of(new ProjectSpec.CapabilitySelection(
                        "authentication",
                        "primary",
                        "org.forgex.auth.sa-token",
                        "1.0.0",
                        Json.mapper().createObjectNode())),
                Json.mapper().createObjectNode(),
                null,
                true,
                List.of("CAPABILITY_FEATURE_GAP"));
        outcome = resolver.resolve(spec, false);
        assertThat(outcome.status()).isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();
    }

    @Test
    void planValidatesAgainstFrozenSchema() throws Exception {
        JsonSchema schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(Json.mapper()
                        .readTree(repoRoot.resolve("schemas/generation/generation-plan.schema.json")
                                .toFile()));
        var errors = schema.validate(outcome.plan());
        assertThat(errors).as("plan schema violations: %s", errors).isEmpty();
    }

    @Test
    void planHashIsStableAcrossRuns() {
        ResolutionOutcome second = resolver.resolve(spec, false);
        assertThat(second.plan().path("planHash").asText())
                .isEqualTo(outcome.plan().path("planHash").asText());
    }

    private static TemplatePackageRecord templateRecord() {
        try {
            JsonNode node = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
                    .readTree(repoRoot.resolve("examples/packages/templates/spring-boot-web/template.yaml")
                            .toFile());
            String canonical = dev.forgex.core.packages.CanonicalJson.serialize(node);
            String id = node.path("id").asText();
            String version = node.path("version").asText();
            List<String> provides = new ArrayList<>();
            node.path("providesCapabilities").forEach(c -> provides.add(c.asText()));
            return new TemplatePackageRecord(
                    "01JTESTTEMPLATE0000000000001",
                    id,
                    version,
                    "1",
                    node.path("name").asText(),
                    node.path("description").asText(),
                    "Apache-2.0",
                    node.path("projectKind").asText(),
                    canonical,
                    "a".repeat(64),
                    "templates/" + version + ".zip",
                    "a".repeat(64),
                    4096,
                    12,
                    ValidationStatus.VALID,
                    "{\"diagnostics\":[]}",
                    LifecycleStatus.ENABLED,
                    TrustLevel.OFFICIAL,
                    node.path("minimumForgeXVersion").asText(),
                    "system",
                    dev.forgex.core.packages.PackageVisibility.SHARED,
                    dev.forgex.core.packages.Json.toJson(provides),
                    false,
                    Instant.parse("2026-12-07T00:00:00Z"),
                    Instant.parse("2026-12-07T00:00:00Z"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static ProviderPackageRecord providerRecord() {
        try {
            JsonNode node = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
                    .readTree(repoRoot.resolve("examples/packages/providers/sa-token/provider.yaml")
                            .toFile());
            String canonical = dev.forgex.core.packages.CanonicalJson.serialize(node);
            return new ProviderPackageRecord(
                    "01JTESTPROVIDER0000000000001",
                    node.path("id").asText(),
                    node.path("version").asText(),
                    "1",
                    node.path("name").asText(),
                    node.path("description").asText(),
                    "Apache-2.0",
                    node.path("category").asText(),
                    canonical,
                    "b".repeat(64),
                    "providers/1.0.0.zip",
                    "b".repeat(64),
                    2048,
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
                    Instant.parse("2026-12-07T00:00:00Z"),
                    Instant.parse("2026-12-07T00:00:00Z"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private record FakeTemplates(Map<String, List<TemplatePackageRecord>> byId) implements TemplatePackageRepository {
        @Override
        public Optional<TemplatePackageRecord> findByPackageIdAndVersion(String packageId, String version) {
            return byId.getOrDefault(packageId, List.of()).stream()
                    .filter(record -> record.version().equals(version))
                    .findFirst();
        }

        @Override
        public Optional<TemplatePackageRecord> findByInstanceId(String instanceId) {
            return byId.values().stream()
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
                    new ArrayList<>(byId.keySet().stream().sorted().toList()), request, byId.size());
        }

        @Override
        public List<TemplatePackageRecord> listVersions(String packageId) {
            return byId.getOrDefault(packageId, List.of());
        }

        @Override
        public List<TemplatePackageRecord> listByInstalledBy(String installedBy) {
            return byId.values().stream()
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

    private record FakeProviders(Map<String, List<ProviderPackageRecord>> byId) implements ProviderPackageRepository {
        @Override
        public Optional<ProviderPackageRecord> findByPackageIdAndVersion(String packageId, String version) {
            return byId.getOrDefault(packageId, List.of()).stream()
                    .filter(record -> record.version().equals(version))
                    .findFirst();
        }

        @Override
        public Optional<ProviderPackageRecord> findByInstanceId(String instanceId) {
            return byId.values().stream()
                    .flatMap(List::stream)
                    .filter(record -> record.instanceId().equals(instanceId))
                    .findFirst();
        }

        @Override
        public List<ProviderPackageRecord> listEnabledByCapability(String capabilityId) {
            return byId.values().stream()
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
                    new ArrayList<>(byId.keySet().stream().sorted().toList()), request, byId.size());
        }

        @Override
        public List<ProviderPackageRecord> listVersions(String packageId) {
            return byId.getOrDefault(packageId, List.of());
        }

        @Override
        public List<ProviderPackageRecord> listByInstalledBy(String installedBy) {
            return byId.values().stream()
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

    private static final class FakeCapabilities implements CapabilityDefinitionRepository {
        private final List<CapabilityDefinition> definitions;

        FakeCapabilities() {
            byte[] content = readResource("catalog/capabilities.yaml");
            var root = CatalogParsers.parseYaml(content);
            this.definitions = CatalogParsers.parseCapabilities(root, CatalogParsers.catalogVersion(root));
        }

        private static byte[] readResource(String path) {
            try (var stream = GenerationPlanSchemaTest.class.getClassLoader().getResourceAsStream(path)) {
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

    private static final class FakeCompatibility implements CompatibilityCatalogRepository {
        private final CompatibilityCatalogRepository.StoredCatalog stored;

        FakeCompatibility() {
            byte[] content = readResource("catalog/compatibility.yaml");
            var root = CatalogParsers.parseYaml(content);
            this.stored = new CompatibilityCatalogRepository.StoredCatalog(
                    CatalogParsers.catalogVersion(root),
                    dev.forgex.core.packages.CanonicalJson.serialize(root),
                    "c".repeat(64),
                    true);
        }

        private static byte[] readResource(String path) {
            try (var stream = GenerationPlanSchemaTest.class.getClassLoader().getResourceAsStream(path)) {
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

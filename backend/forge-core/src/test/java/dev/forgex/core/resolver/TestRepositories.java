package dev.forgex.core.resolver;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TemplatePackageRecord;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory package repositories plus bundled catalog fakes shared by resolver/generator tests.
 * Test-scoped only; production code must use the JDBC adapters.
 */
public final class TestRepositories {

    private static final Instant NOW = Instant.parse("2026-12-07T00:00:00Z");

    public final Map<String, List<TemplatePackageRecord>> templates = new HashMap<>();
    public final Map<String, List<ProviderPackageRecord>> providers = new HashMap<>();

    public synchronized void installTemplate(TemplatePackageRecord record) {
        templates.computeIfAbsent(record.packageId(), key -> new ArrayList<>()).add(record);
    }

    public synchronized void installProvider(ProviderPackageRecord record) {
        providers.computeIfAbsent(record.packageId(), key -> new ArrayList<>()).add(record);
    }

    public static TemplatePackageRecord templateRecord(String manifestJson) {
        return templateRecordWithDigest(manifestJson, "a".repeat(64), "templates/" + versionOf(manifestJson) + ".zip");
    }

    public static TemplatePackageRecord templateRecordWithDigest(
            String manifestJson, String archiveSha256, String storageKey) {
        JsonNode node = Json.parseJson(manifestJson);
        String canonical = CanonicalJson.serialize(node);
        String id = node.path("id").asText();
        String version = node.path("version").asText();
        List<String> provides = new ArrayList<>();
        node.path("providesCapabilities").forEach(capability -> provides.add(capability.asText()));
        return new TemplatePackageRecord(
                "01JTEMPLATE0000000000000001",
                id,
                version,
                node.path("schemaVersion").asText("1"),
                node.path("name").asText(),
                node.path("description").asText(),
                node.path("license").asText("Apache-2.0"),
                node.path("projectKind").asText(),
                canonical,
                dev.forgex.common.hash.Sha256.hex(canonical),
                storageKey,
                archiveSha256,
                4096,
                16,
                ValidationStatus.VALID,
                "{\"diagnostics\":[]}",
                LifecycleStatus.ENABLED,
                TrustLevel.OFFICIAL,
                node.path("minimumForgeXVersion").asText(">=0.1.0 <1.0.0"),
                "system",
                dev.forgex.core.packages.PackageVisibility.SHARED,
                Json.toJson(provides),
                false,
                NOW,
                NOW);
    }

    private static String versionOf(String manifestJson) {
        return Json.parseJson(manifestJson).path("version").asText();
    }

    public static ProviderPackageRecord providerRecord(String manifestJson) {
        return providerRecordWithDigest(manifestJson, "b".repeat(64), "providers/" + versionOf(manifestJson) + ".zip");
    }

    public static ProviderPackageRecord providerRecordWithDigest(
            String manifestJson, String archiveSha256, String storageKey) {
        JsonNode node = Json.parseJson(manifestJson);
        String canonical = CanonicalJson.serialize(node);
        return new ProviderPackageRecord(
                "01JPROVIDER00000000000000001",
                node.path("id").asText(),
                node.path("version").asText(),
                node.path("schemaVersion").asText("1"),
                node.path("name").asText(),
                node.path("description").asText(),
                node.path("license").asText("Apache-2.0"),
                node.path("category").asText("identity"),
                canonical,
                dev.forgex.common.hash.Sha256.hex(canonical),
                storageKey,
                archiveSha256,
                2048,
                8,
                ValidationStatus.VALID,
                "{\"diagnostics\":[]}",
                LifecycleStatus.ENABLED,
                TrustLevel.OFFICIAL,
                node.path("minimumForgeXVersion").asText(">=0.1.0 <1.0.0"),
                "system",
                dev.forgex.core.packages.PackageVisibility.SHARED,
                capabilitiesJson(node),
                false,
                NOW,
                NOW);
    }

    private static String capabilitiesJson(JsonNode manifest) {
        List<String> ids = new ArrayList<>();
        manifest.path("capabilities")
                .forEach(capability -> ids.add(capability.path("id").asText()));
        return Json.toJson(ids);
    }

    public TemplatePackageRepository templateRepository() {
        return new TemplatePackageRepository() {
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
            public Page<String> listPackageIds(
                    PageRequest request, String projectKind, String buildSystem, String q, boolean enabledOnly) {
                return Page.of(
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
        };
    }

    public ProviderPackageRepository providerRepository() {
        return new ProviderPackageRepository() {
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
            public Page<String> listPackageIds(
                    PageRequest request, String category, String capability, String q, boolean enabledOnly) {
                return Page.of(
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
        };
    }

    public CapabilityDefinitionRepository capabilityRepository() {
        byte[] content = resource("catalog/capabilities.yaml");
        var root = CatalogParsers.parseYaml(content);
        List<CapabilityDefinition> definitions =
                CatalogParsers.parseCapabilities(root, CatalogParsers.catalogVersion(root));
        return new CapabilityDefinitionRepository() {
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
        };
    }

    public CompatibilityCatalogRepository compatibilityRepository() {
        byte[] content = resource("catalog/compatibility.yaml");
        var root = CatalogParsers.parseYaml(content);
        var stored = new CompatibilityCatalogRepository.StoredCatalog(
                CatalogParsers.catalogVersion(root),
                CanonicalJson.serialize(root),
                "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc",
                true);
        return new CompatibilityCatalogRepository() {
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
        };
    }

    private static byte[] resource(String path) {
        try (var stream = TestRepositories.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled resource: " + path);
            }
            return stream.readAllBytes();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

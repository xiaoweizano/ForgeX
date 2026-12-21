package dev.forgex.cli;

import dev.forgex.common.hash.Sha256;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TemplatePackageRecord;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import dev.forgex.core.validator.ArchiveInspection;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ArchiveLimits;
import dev.forgex.core.validator.ManifestValidationResult;
import dev.forgex.core.validator.ManifestValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory package and catalog store backing the CLI generate command. Local packages (a ZIP or a
 * source directory) are validated with the exact server pipeline and then held in memory as the
 * same records the resolver and generator consume; no database, no persistence. The catalogs come
 * from the bundled resources, so a local generation sees the same compatibility rules as the
 * platform.
 */
final class LocalPackageStore {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final Map<String, byte[]> blobs = new ConcurrentHashMap<>();
    private final Map<String, List<TemplatePackageRecord>> templates = new LinkedHashMap<>();
    private final Map<String, List<ProviderPackageRecord>> providers = new LinkedHashMap<>();

    /** Loads one local package; content is untrusted until the archive/manifest checks pass. */
    void install(PackageType type, Path path, ArchiveLimits limits) throws IOException {
        byte[] archive = loadArchive(path);
        ArchiveInspector inspector = new ArchiveInspector();
        ArchiveInspection inspection = inspector.inspect(type, archive, limits);
        if (inspection.report().hasErrors() || inspection.manifestBytes() == null) {
            throw new IOException("The " + type.apiName() + " package '" + path + "' failed archive validation: "
                    + firstError(inspection.report()));
        }
        ManifestValidationResult manifestResult =
                new ManifestValidator().validate(type, inspection.manifestBytes(), inspection.contents());
        if (manifestResult.manifest() == null || manifestResult.report().hasErrors()) {
            throw new IOException("The " + type.apiName() + " package '" + path + "' has an invalid manifest: "
                    + firstError(manifestResult.report()));
        }
        String canonical = CanonicalJson.serialize(manifestResult.manifest());
        String storageKey = type.apiName() + "s/local/" + path.getFileName() + ".zip";
        blobs.put(storageKey, archive);
        String packageId = manifestResult.manifest().path("id").asText();
        if (type == PackageType.PROVIDER) {
            providers
                    .computeIfAbsent(packageId, key -> new ArrayList<>())
                    .add(providerRecord(
                            canonical, Sha256.hex(archive), storageKey, inspection.entryCount(), archive.length));
        } else {
            templates
                    .computeIfAbsent(packageId, key -> new ArrayList<>())
                    .add(templateRecord(
                            canonical, Sha256.hex(archive), storageKey, inspection.entryCount(), archive.length));
        }
    }

    TemplatePackageRepository templateRepository() {
        return new TemplatePackageRepository() {
            @Override
            public Optional<TemplatePackageRecord> findByPackageIdAndVersion(String packageId, String version) {
                return versionsOf(templates.get(packageId))
                        .filter(record -> record.version().equals(version))
                        .findFirst();
            }

            @Override
            public Optional<TemplatePackageRecord> findByInstanceId(String instanceId) {
                return byInstance(templates, instanceId);
            }

            @Override
            public Page<String> listPackageIds(
                    PageRequest request, String projectKind, String buildSystem, String q, boolean enabledOnly) {
                return Page.of(
                        new ArrayList<>(templates.keySet().stream().sorted().toList()), request, templates.size());
            }

            @Override
            public List<TemplatePackageRecord> listVersions(String packageId) {
                return versionsOf(templates.get(packageId)).toList();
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

    ProviderPackageRepository providerRepository() {
        return new ProviderPackageRepository() {
            @Override
            public Optional<ProviderPackageRecord> findByPackageIdAndVersion(String packageId, String version) {
                return versionsOf(providers.get(packageId))
                        .filter(record -> record.version().equals(version))
                        .findFirst();
            }

            @Override
            public Optional<ProviderPackageRecord> findByInstanceId(String instanceId) {
                return byInstance(providers, instanceId);
            }

            @Override
            public Page<String> listPackageIds(
                    PageRequest request, String category, String capability, String q, boolean enabledOnly) {
                return Page.of(
                        new ArrayList<>(providers.keySet().stream().sorted().toList()), request, providers.size());
            }

            @Override
            public List<ProviderPackageRecord> listEnabledByCapability(String capabilityId) {
                return providers.values().stream()
                        .flatMap(List::stream)
                        .filter(record -> record.capabilitiesJson().contains("\"" + capabilityId + "\""))
                        .toList();
            }

            @Override
            public List<ProviderPackageRecord> listVersions(String packageId) {
                return versionsOf(providers.get(packageId)).toList();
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

    PackageBlobStore blobStore() {
        return new PackageBlobStore() {
            @Override
            public String store(PackageType type, byte[] content) {
                throw new UnsupportedOperationException("CLI generation reads preloaded packages only.");
            }

            @Override
            public byte[] read(PackageType type, String storageKey) {
                byte[] content = blobs.get(storageKey);
                if (content == null) {
                    throw new IllegalStateException("Package blob is not loaded: " + storageKey);
                }
                return content;
            }
        };
    }

    CapabilityDefinitionRepository capabilityRepository() {
        List<CapabilityDefinition> definitions = CatalogParsers.parseCapabilities(
                CatalogParsers.parseYaml(resource("catalog/capabilities.yaml")),
                CatalogParsers.catalogVersion(CatalogParsers.parseYaml(resource("catalog/capabilities.yaml"))));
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

    CompatibilityCatalogRepository compatibilityRepository() {
        var root = CatalogParsers.parseYaml(resource("catalog/compatibility.yaml"));
        var stored = new CompatibilityCatalogRepository.StoredCatalog(
                CatalogParsers.catalogVersion(root),
                CanonicalJson.serialize(root),
                Sha256.hex(CanonicalJson.serialize(root)),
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

    private static <T extends dev.forgex.core.packages.InstalledPackageRecord> java.util.stream.Stream<T> versionsOf(
            List<T> records) {
        return records == null ? java.util.stream.Stream.empty() : records.stream();
    }

    private static <T extends dev.forgex.core.packages.InstalledPackageRecord> Optional<T> byInstance(
            Map<String, List<T>> store, String instanceId) {
        return store.values().stream()
                .flatMap(List::stream)
                .filter(record -> record.instanceId().equals(instanceId))
                .findFirst();
    }

    private TemplatePackageRecord templateRecord(
            String manifestJson, String archiveSha256, String storageKey, int entryCount, long archiveSize) {
        var node = Json.parseJson(manifestJson);
        return new TemplatePackageRecord(
                instanceId(),
                node.path("id").asText(),
                node.path("version").asText(),
                node.path("schemaVersion").asText("1"),
                node.path("name").asText(),
                node.path("description").asText(),
                node.path("license").asText("Apache-2.0"),
                node.path("projectKind").asText(),
                manifestJson,
                Sha256.hex(manifestJson),
                storageKey,
                archiveSha256,
                archiveSize,
                entryCount,
                ValidationStatus.VALID,
                "{\"diagnostics\":[]}",
                LifecycleStatus.ENABLED,
                TrustLevel.OFFICIAL,
                node.path("minimumForgeXVersion").asText(">=0.1.0 <1.0.0"),
                "cli",
                dev.forgex.core.packages.PackageVisibility.SHARED,
                node.path("providesCapabilities").toString(),
                false,
                NOW,
                NOW);
    }

    private ProviderPackageRecord providerRecord(
            String manifestJson, String archiveSha256, String storageKey, int entryCount, long archiveSize) {
        var node = Json.parseJson(manifestJson);
        var capabilities = new ArrayList<String>();
        node.path("capabilities")
                .forEach(capability -> capabilities.add(capability.path("id").asText()));
        return new ProviderPackageRecord(
                instanceId(),
                node.path("id").asText(),
                node.path("version").asText(),
                node.path("schemaVersion").asText("1"),
                node.path("name").asText(),
                node.path("description").asText(),
                node.path("license").asText("Apache-2.0"),
                node.path("category").asText("identity"),
                manifestJson,
                Sha256.hex(manifestJson),
                storageKey,
                archiveSha256,
                archiveSize,
                entryCount,
                ValidationStatus.VALID,
                "{\"diagnostics\":[]}",
                LifecycleStatus.ENABLED,
                TrustLevel.OFFICIAL,
                node.path("minimumForgeXVersion").asText(">=0.1.0 <1.0.0"),
                "cli",
                dev.forgex.core.packages.PackageVisibility.SHARED,
                Json.toJson(capabilities),
                false,
                NOW,
                NOW);
    }

    private static String instanceId() {
        return "CLI" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 22);
    }

    private static String firstError(dev.forgex.core.validator.PackageValidationReport report) {
        return report.diagnostics().stream()
                .findFirst()
                .map(diagnostic -> diagnostic.code() + " " + diagnostic.message())
                .orElse("unknown error");
    }

    private static byte[] loadArchive(Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new IOException("path does not exist: " + path);
        }
        if (Files.isDirectory(path)) {
            Map<String, byte[]> files = new HashMap<>();
            try (var walk = Files.walk(path)) {
                for (Path file : walk.filter(Files::isRegularFile).toList()) {
                    files.put(path.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
                }
            }
            return DeterministicZip.build(files);
        }
        return Files.readAllBytes(path);
    }

    private static byte[] resource(String path) {
        try (var stream = LocalPackageStore.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled resource: " + path);
            }
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

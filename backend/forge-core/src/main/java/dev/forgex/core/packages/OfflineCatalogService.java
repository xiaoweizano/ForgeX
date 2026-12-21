package dev.forgex.core.packages;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline / air-gapped package catalog bundles (V2.1): one deterministic ZIP carrying the archives
 * of every enabled, non-tombstoned provider and template version plus a manifest. Bundles are
 * built for transfer into isolated networks; importing one re-runs the regular package pipeline
 * (archive safety, manifest validation, signature and policy checks) for every archive.
 */
public class OfflineCatalogService {

    public static final String FORMAT = "forgex.offline-catalog";
    public static final int FORMAT_VERSION = 1;
    public static final String MANIFEST_PATH = "catalog.json";
    private static final String PACKAGES_DIR = "packages/";
    private static final long MAX_BUNDLE_BYTES = 128L * 1024 * 1024;

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final PackageBlobStore blobStore;
    private final PackageImportService importService;

    public OfflineCatalogService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            PackageBlobStore blobStore,
            PackageImportService importService) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.blobStore = blobStore;
        this.importService = importService;
    }

    /** One exported package version. */
    public record ExportedPackage(String type, String packageId, String version, String archiveSha256, String path) {}

    /** A built offline bundle plus its deterministic listing. */
    public record Bundle(byte[] zip, List<ExportedPackage> packages, String sha256) {}

    /** One archive processed by an import. */
    public record ImportedPackage(
            String type,
            String packageId,
            String version,
            String outcome,
            boolean idempotent,
            boolean signed,
            String publisherId) {}

    public record ImportResult(int total, int imported, int idempotent, int failed, List<ImportedPackage> packages) {}

    /** Builds a deterministic bundle of every enabled, valid, non-tombstoned package version. */
    public Bundle exportBundle() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        List<ExportedPackage> exported = new ArrayList<>();
        ArrayNode manifestPackages = Json.mapper().createArrayNode();
        for (String packageId : allPackageIds(true)) {
            addToBundle(
                    PackageType.PROVIDER,
                    providerRepository.listVersions(packageId),
                    files,
                    exported,
                    manifestPackages);
        }
        for (String packageId : allPackageIds(false)) {
            addToBundle(
                    PackageType.TEMPLATE,
                    templateRepository.listVersions(packageId),
                    files,
                    exported,
                    manifestPackages);
        }
        ObjectNode manifest = Json.mapper().createObjectNode();
        manifest.put("format", FORMAT);
        manifest.put("formatVersion", FORMAT_VERSION);
        manifest.put("packageCount", exported.size());
        manifest.set("packages", manifestPackages);
        files.put(MANIFEST_PATH, CanonicalJson.serialize(manifest).getBytes(StandardCharsets.UTF_8));
        byte[] zip = DeterministicZip.build(files);
        return new Bundle(zip, List.copyOf(exported), dev.forgex.common.hash.Sha256.hex(zip));
    }

    /** Every package id of one type, walking the paged repository API (max 200 per page). */
    private java.util.List<String> allPackageIds(boolean provider) {
        java.util.List<String> ids = new ArrayList<>();
        int page = 1;
        while (true) {
            var result = provider
                    ? providerRepository.listPackageIds(
                            new dev.forgex.core.shared.PageRequest(page, 200), null, null, null, false)
                    : templateRepository.listPackageIds(
                            new dev.forgex.core.shared.PageRequest(page, 200), null, null, null, false);
            ids.addAll(result.items());
            if (page >= result.totalPages() || result.items().isEmpty()) {
                return ids;
            }
            page++;
        }
    }

    private void addToBundle(
            PackageType type,
            List<? extends InstalledPackageRecord> versions,
            Map<String, byte[]> files,
            List<ExportedPackage> exported,
            ArrayNode manifestPackages) {
        versions.stream()
                .filter(record -> !record.tombstoned())
                .filter(record -> record.lifecycleStatus() == LifecycleStatus.ENABLED)
                .filter(record -> record.validationStatus() == ValidationStatus.VALID)
                .sorted(Comparator.comparing(InstalledPackageRecord::packageId)
                        .thenComparing(InstalledPackageRecord::version))
                .forEach(record -> {
                    InstalledPackageRecord item = record;
                    byte[] archive = blobStore.read(type, item.archiveStorageKey());
                    String path =
                            PACKAGES_DIR + type.apiName() + "/" + item.packageId() + "/" + item.version() + ".zip";
                    files.put(path, archive);
                    ExportedPackage entry = new ExportedPackage(
                            type.apiName(),
                            item.packageId(),
                            item.version(),
                            dev.forgex.common.hash.Sha256.hex(archive),
                            path);
                    exported.add(entry);
                    ObjectNode node = manifestPackages.addObject();
                    node.put("type", entry.type());
                    node.put("id", entry.packageId());
                    node.put("version", entry.version());
                    node.put("archiveSha256", entry.archiveSha256());
                    node.put("path", entry.path());
                });
    }

    /**
     * Imports every archive of an offline bundle through the regular import pipeline. Each package
     * keeps its own outcome; a failed archive does not stop the others. The bundle is rejected as a
     * whole when the manifest is missing, malformed or does not match the archives it lists.
     */
    public ImportResult importBundle(byte[] zip, String actor, String traceId) {
        if (zip == null || zip.length == 0) {
            throw invalid("The offline catalog bundle is empty.");
        }
        if (zip.length > MAX_BUNDLE_BYTES) {
            throw invalid("The offline catalog bundle exceeds " + MAX_BUNDLE_BYTES + " bytes.");
        }
        Map<String, byte[]> entries = readZip(zip);
        byte[] manifestBytes = entries.get(MANIFEST_PATH);
        if (manifestBytes == null) {
            throw invalid("The offline catalog bundle has no " + MANIFEST_PATH + " manifest.");
        }
        JsonNode manifest;
        try {
            manifest = Json.parseJson(new String(manifestBytes, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw invalid("The offline catalog manifest is not valid JSON.");
        }
        if (!FORMAT.equals(manifest.path("format").asText())) {
            throw invalid("Unsupported offline catalog format '"
                    + manifest.path("format").asText() + "'.");
        }
        if (manifest.path("formatVersion").asInt() != FORMAT_VERSION) {
            throw invalid("Unsupported offline catalog format version "
                    + manifest.path("formatVersion").asInt() + ".");
        }
        JsonNode listed = manifest.path("packages");
        if (!listed.isArray()) {
            throw invalid("The offline catalog manifest has no packages list.");
        }
        List<ImportedPackage> results = new ArrayList<>();
        int imported = 0;
        int idempotent = 0;
        int failed = 0;
        for (JsonNode entry : listed) {
            String typeValue = entry.path("type").asText();
            String packageId = entry.path("id").asText();
            String version = entry.path("version").asText();
            String path = entry.path("path").asText();
            String expectedSha = entry.path("archiveSha256").asText();
            byte[] archive = entries.get(path);
            if (archive == null || path.isBlank() || !path.startsWith(PACKAGES_DIR)) {
                results.add(new ImportedPackage(typeValue, packageId, version, "FAILED", false, false, null));
                failed++;
                continue;
            }
            if (!dev.forgex.common.hash.Sha256.hex(archive).equalsIgnoreCase(expectedSha)) {
                results.add(new ImportedPackage(typeValue, packageId, version, "FAILED", false, false, null));
                failed++;
                continue;
            }
            PackageType type;
            try {
                type = PackageType.parse(typeValue);
            } catch (IllegalArgumentException e) {
                results.add(new ImportedPackage(typeValue, packageId, version, "FAILED", false, false, null));
                failed++;
                continue;
            }
            try {
                // Offline bundle archives enter the shared catalog as regular uploads; the bundle
                // export only lists enabled packages, so they arrive DISABLED + UNTRUSTED and need
                // the usual explicit enable step.
                ImportCommand command = new ImportCommand(
                        type,
                        archive,
                        path,
                        PackageSourceType.OFFLINE_CATALOG,
                        null,
                        null,
                        actor,
                        traceId,
                        false,
                        PackageVisibility.SHARED);
                PackageImportResult result = importService.importPackage(command);
                results.add(new ImportedPackage(
                        type.apiName(),
                        result.record().packageId(),
                        result.record().version(),
                        "OK",
                        result.idempotent(),
                        result.signature().verified(),
                        result.signature().publisherId()));
                if (result.idempotent()) {
                    idempotent++;
                } else {
                    imported++;
                }
            } catch (ForgeXException e) {
                results.add(new ImportedPackage(type.apiName(), packageId, version, "FAILED", false, false, null));
                failed++;
            }
        }
        return new ImportResult(listed.size(), imported, idempotent, failed, List.copyOf(results));
    }

    private static Map<String, byte[]> readZip(byte[] zip) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (java.util.zip.ZipInputStream stream =
                new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                if (entry.getName().startsWith("/")
                        || entry.getName().contains("..")
                        || entry.getName().contains("\\")) {
                    throw invalid("The offline catalog bundle contains an unsafe path.");
                }
                if (entries.size() >= 2000) {
                    throw invalid("The offline catalog bundle has too many entries.");
                }
                entries.put(entry.getName(), stream.readAllBytes());
            }
        } catch (java.io.IOException e) {
            throw invalid("The offline catalog bundle is not a valid ZIP archive.");
        }
        return entries;
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }
}

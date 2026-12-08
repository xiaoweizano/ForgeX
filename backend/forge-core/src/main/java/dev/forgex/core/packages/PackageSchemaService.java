package dev.forgex.core.packages;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Serves the JSON Schema documents bundled inside installed packages (provider configuration
 * schemas, template parameter schemas) for wizard configuration forms. Only the active enabled
 * version of a package is exposed; entries are read from the stored archive with strict path and
 * size checks. No package code is ever executed (ADR-013).
 */
public class PackageSchemaService {

    /** A schema document read from an installed package. */
    public record PackageSchema(String packageId, String version, String manifestField, JsonNode schema) {}

    /** Hard cap for one extracted schema document; schemas are small metadata files. */
    private static final int MAX_SCHEMA_BYTES = 512 * 1024;

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final PackageBlobStore blobStore;

    public PackageSchemaService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            PackageBlobStore blobStore) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.blobStore = blobStore;
    }

    /** Provider configuration schema of the active enabled version. */
    public PackageSchema providerConfigurationSchema(String packageId) {
        ProviderPackageRecord record = enabledProvider(packageId);
        return readSchema(
                PackageType.PROVIDER,
                record,
                manifestPath(record.manifestJson(), "configurationSchema"),
                "configurationSchema");
    }

    /** Template parameter schema of the active enabled version. */
    public PackageSchema templateParametersSchema(String packageId) {
        TemplatePackageRecord record = enabledTemplate(packageId);
        return readSchema(
                PackageType.TEMPLATE,
                record,
                manifestPath(record.manifestJson(), "parametersSchema"),
                "parametersSchema");
    }

    private ProviderPackageRecord enabledProvider(String packageId) {
        return providerRepository.listVersions(packageId).stream()
                .filter(record -> record.lifecycleStatus() == LifecycleStatus.ENABLED)
                .findFirst()
                .orElseThrow(() -> unknownPackage(PackageType.PROVIDER, packageId));
    }

    private TemplatePackageRecord enabledTemplate(String packageId) {
        return templateRepository.listVersions(packageId).stream()
                .filter(record -> record.lifecycleStatus() == LifecycleStatus.ENABLED)
                .findFirst()
                .orElseThrow(() -> unknownPackage(PackageType.TEMPLATE, packageId));
    }

    private static ForgeXException unknownPackage(PackageType type, String packageId) {
        return new ForgeXException(
                ApiErrorCode.NOT_FOUND, "No enabled " + type.apiName() + " with that id, or it declares no schema.");
    }

    private static Optional<String> manifestPath(String manifestJson, String field) {
        JsonNode manifest = Json.parseJson(manifestJson);
        JsonNode value = manifest.path(field);
        if (!value.isTextual() || value.asText().isBlank()) {
            return Optional.empty();
        }
        return Optional.of(value.asText());
    }

    private PackageSchema readSchema(
            PackageType type, InstalledPackageRecord record, Optional<String> declaredPath, String manifestField) {
        String path = declaredPath.orElseThrow(() -> unknownPackage(type, record.packageId()));
        byte[] archive = blobStore.read(type, record.archiveStorageKey());
        byte[] schemaBytes = extractEntry(archive, path, type, record);
        JsonNode schema = Json.parseJson(new String(schemaBytes, java.nio.charset.StandardCharsets.UTF_8));
        if (!schema.isObject()) {
            throw new ForgeXException(
                    ApiErrorCode.PACKAGE_INVALID, "The package schema document is not a JSON object.");
        }
        return new PackageSchema(record.packageId(), record.version(), manifestField, schema);
    }

    /** Reads exactly the declared entry from the package archive; traversal and oversize are rejected. */
    private static byte[] extractEntry(
            byte[] archive, String declaredPath, PackageType type, InstalledPackageRecord record) {
        String normalized = normalizeEntryPath(declaredPath);
        if (normalized == null) {
            throw new ForgeXException(
                    ApiErrorCode.PACKAGE_INVALID, "The declared schema path is not a safe relative path.");
        }
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!normalized.equals(normalizeEntryPath(entry.getName()))) {
                    continue;
                }
                byte[] content = zip.readNBytes(MAX_SCHEMA_BYTES + 1);
                if (content.length > MAX_SCHEMA_BYTES) {
                    throw new ForgeXException(
                            ApiErrorCode.PACKAGE_INVALID, "The schema document exceeds the size limit.");
                }
                return content;
            }
        } catch (IOException e) {
            throw new ForgeXException(
                    ApiErrorCode.INTERNAL_ERROR, "Failed to read the stored " + type.apiName() + " archive.", e);
        }
        throw new ForgeXException(
                ApiErrorCode.PACKAGE_INVALID,
                "Declared schema file is missing in " + type.apiName() + " " + record.packageId() + ".");
    }

    private static String normalizeEntryPath(String path) {
        Objects.requireNonNull(path, "path");
        if (path.isBlank() || path.startsWith("/") || path.contains("\\")) {
            return null;
        }
        String[] segments = path.split("/");
        StringBuilder normalized = new StringBuilder();
        for (String segment : segments) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                return null;
            }
            if (normalized.length() > 0) {
                normalized.append('/');
            }
            normalized.append(segment);
        }
        return normalized.isEmpty() ? null : normalized.toString();
    }
}

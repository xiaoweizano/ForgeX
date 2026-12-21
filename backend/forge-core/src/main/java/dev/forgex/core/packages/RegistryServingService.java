package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import java.util.ArrayList;
import java.util.List;

/**
 * Serving side of the private registry feature (V2.2, ADR-043): lets a ForgeX server act as a
 * registry for peers by listing every ENABLED, SHARED package version (with archive hashes so
 * consumers can pin) and serving the stored archive bytes. Private submissions are never exposed;
 * enabled versions keep their trust semantics on the consumer side (DISABLED + UNTRUSTED there).
 */
public class RegistryServingService {

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final PackageBlobStore blobStore;

    public RegistryServingService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            PackageBlobStore blobStore) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.blobStore = blobStore;
    }

    /** Every enabled shared provider/template version, providers first then templates, id-ordered. */
    public List<RegistryClient.RegistryPackage> listSharedEnabled() {
        List<RegistryClient.RegistryPackage> packages = new ArrayList<>();
        collect(
                providerRepository
                        .listPackageIds(new dev.forgex.core.shared.PageRequest(1, 200), null, null, null, true)
                        .items(),
                PackageType.PROVIDER,
                packages);
        collect(
                templateRepository
                        .listPackageIds(new dev.forgex.core.shared.PageRequest(1, 200), null, null, null, true)
                        .items(),
                PackageType.TEMPLATE,
                packages);
        return List.copyOf(packages);
    }

    /** The stored archive of one enabled shared version; absent, disabled or private → 404. */
    public byte[] archive(PackageType type, String packageId, String version) {
        InstalledPackageRecord record = type == PackageType.PROVIDER
                ? providerRepository
                        .findByPackageIdAndVersion(packageId, version)
                        .orElse(null)
                : templateRepository
                        .findByPackageIdAndVersion(packageId, version)
                        .orElse(null);
        if (record == null
                || record.lifecycleStatus() != LifecycleStatus.ENABLED
                || record.visibility() != PackageVisibility.SHARED) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No enabled shared package version with that id.");
        }
        byte[] archive = blobStore.read(type, record.archiveStorageKey());
        if (archive == null) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "The package archive is no longer available.");
        }
        return archive;
    }

    private void collect(List<String> packageIds, PackageType type, List<RegistryClient.RegistryPackage> target) {
        for (String packageId : packageIds) {
            List<? extends InstalledPackageRecord> versions = type == PackageType.PROVIDER
                    ? providerRepository.listVersions(packageId)
                    : templateRepository.listVersions(packageId);
            for (InstalledPackageRecord record : versions) {
                if (record.lifecycleStatus() == LifecycleStatus.ENABLED
                        && record.visibility() == PackageVisibility.SHARED) {
                    target.add(new RegistryClient.RegistryPackage(
                            type.apiName(),
                            record.packageId(),
                            record.version(),
                            record.name(),
                            record.license(),
                            record.archiveSha256(),
                            record.archiveSizeBytes()));
                }
            }
        }
    }
}

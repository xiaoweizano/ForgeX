package dev.forgex.core.packages;

import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Read-side catalog over installed packages. Summaries show the latest non-tombstoned version;
 * default listings contain enabled versions only (ADR-014).
 */
public class PackageCatalogService {

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;

    public PackageCatalogService(
            ProviderPackageRepository providerRepository, TemplatePackageRepository templateRepository) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
    }

    public Page<TemplateSummary> listTemplates(PageRequest request, String projectKind, String buildSystem, String q) {
        Page<String> ids = templateRepository.listPackageIds(request, projectKind, buildSystem, q, true);
        List<TemplateSummary> summaries = ids.items().stream()
                .map(id -> latest(templateRepository.listVersions(id)))
                .flatMap(Optional::stream)
                .map(PackageCatalogService::toTemplateSummary)
                .toList();
        return Page.of(summaries, request, ids.totalItems());
    }

    public Page<ProviderSummary> listProviders(PageRequest request, String category, String capability, String q) {
        Page<String> ids = providerRepository.listPackageIds(request, category, capability, q, true);
        List<ProviderSummary> summaries = ids.items().stream()
                .map(id -> latest(providerRepository.listVersions(id)))
                .flatMap(Optional::stream)
                .map(PackageCatalogService::toProviderSummary)
                .toList();
        return Page.of(summaries, request, ids.totalItems());
    }

    public List<PackageVersionView> templateVersions(String packageId) {
        return templateRepository.listVersions(packageId).stream()
                .map(PackageCatalogService::toVersionView)
                .sorted(Comparator.comparing(PackageVersionView::version, CatalogServiceOrder.DESC))
                .toList();
    }

    public List<PackageVersionView> providerVersions(String packageId) {
        return providerRepository.listVersions(packageId).stream()
                .map(PackageCatalogService::toVersionView)
                .sorted(Comparator.comparing(PackageVersionView::version, CatalogServiceOrder.DESC))
                .toList();
    }

    private static <R extends InstalledPackageRecord> Optional<R> latest(List<R> versions) {
        return versions.stream().max(Comparator.comparing(InstalledPackageRecord::version, CatalogServiceOrder.DESC));
    }

    private static TemplateSummary toTemplateSummary(TemplatePackageRecord record) {
        var manifest = Json.parseJson(record.manifestJson());
        return new TemplateSummary(
                record.packageId(),
                record.name(),
                record.version(),
                record.description(),
                record.projectKind(),
                Json.stringList(manifest.path("buildSystems")),
                Json.stringList(parseCapabilities(record.capabilitiesJson())),
                record.lifecycleStatus(),
                record.trustLevel());
    }

    private static ProviderSummary toProviderSummary(ProviderPackageRecord record) {
        return new ProviderSummary(
                record.packageId(),
                record.name(),
                record.version(),
                record.description(),
                record.category(),
                Json.stringList(parseCapabilities(record.capabilitiesJson())),
                record.lifecycleStatus(),
                record.trustLevel());
    }

    private static PackageVersionView toVersionView(InstalledPackageRecord record) {
        var manifest = Json.parseJson(record.manifestJson());
        return new PackageVersionView(
                record.instanceId(),
                record.version(),
                record.validationStatus(),
                record.lifecycleStatus(),
                record.trustLevel(),
                manifest.path("compatibility"),
                record.createdAt());
    }

    private static com.fasterxml.jackson.databind.JsonNode parseCapabilities(String capabilitiesJson) {
        return Json.parseJson(capabilitiesJson == null || capabilitiesJson.isBlank() ? "[]" : capabilitiesJson);
    }

    /** Compares versions by SemVer, falling back to string order for defensively-parsed values. */
    private static final class CatalogServiceOrder implements Comparator<String>, java.io.Serializable {

        private static final CatalogServiceOrder DESC = new CatalogServiceOrder();

        @Override
        public int compare(String left, String right) {
            try {
                return SemVer.parse(right).compareTo(SemVer.parse(left));
            } catch (IllegalArgumentException e) {
                return right.compareTo(left);
            }
        }
    }
}

package dev.forgex.core.packages;

import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Read-side catalog over installed packages. Summaries reflect the version that is actually in
 * effect — the enabled version when one exists, otherwise the latest non-tombstoned version — plus
 * how many versions are installed and whether a newer valid disabled version awaits enabling
 * (package update UX). Default listings contain enabled versions only (ADR-014).
 */
public class PackageCatalogService {

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;

    public PackageCatalogService(
            ProviderPackageRepository providerPackageRepository, TemplatePackageRepository templatePackageRepository) {
        this.providerRepository = providerPackageRepository;
        this.templateRepository = templatePackageRepository;
    }

    public Page<TemplateSummary> listTemplates(PageRequest request, String projectKind, String buildSystem, String q) {
        Page<String> ids = templateRepository.listPackageIds(request, projectKind, buildSystem, q, true);
        List<TemplateSummary> summaries = ids.items().stream()
                .map(id -> templateRepository.listVersions(id))
                .map(PackageCatalogService::toTemplateSummary)
                .flatMap(Optional::stream)
                .toList();
        return Page.of(summaries, request, ids.totalItems());
    }

    public Page<ProviderSummary> listProviders(PageRequest request, String category, String capability, String q) {
        Page<String> ids = providerRepository.listPackageIds(request, category, capability, q, true);
        List<ProviderSummary> summaries = ids.items().stream()
                .map(id -> providerRepository.listVersions(id))
                .map(PackageCatalogService::toProviderSummary)
                .flatMap(Optional::stream)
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

    private static Optional<TemplateSummary> toTemplateSummary(List<TemplatePackageRecord> versions) {
        if (versions.isEmpty()) {
            return Optional.empty();
        }
        TemplatePackageRecord record = effective(versions);
        return Optional.of(new TemplateSummary(
                record.packageId(),
                record.name(),
                record.version(),
                record.description(),
                record.projectKind(),
                Json.stringList(Json.parseJson(record.manifestJson()).path("buildSystems")),
                Json.stringList(parseCapabilities(record.capabilitiesJson())),
                record.lifecycleStatus(),
                record.trustLevel(),
                versions.size(),
                updateAvailable(versions, record)));
    }

    private static Optional<ProviderSummary> toProviderSummary(List<ProviderPackageRecord> versions) {
        if (versions.isEmpty()) {
            return Optional.empty();
        }
        ProviderPackageRecord record = effective(versions);
        return Optional.of(new ProviderSummary(
                record.packageId(),
                record.name(),
                record.version(),
                record.description(),
                record.category(),
                Json.stringList(parseCapabilities(record.capabilitiesJson())),
                record.lifecycleStatus(),
                record.trustLevel(),
                versions.size(),
                updateAvailable(versions, record)));
    }

    /** The version in effect: the enabled one when present, otherwise the latest version. */
    private static <R extends InstalledPackageRecord> R effective(List<R> versions) {
        R latest = versions.stream()
                .max(Comparator.comparing(InstalledPackageRecord::version, CatalogServiceOrder.DESC))
                .orElseThrow();
        return versions.stream()
                .filter(record -> record.lifecycleStatus() == LifecycleStatus.ENABLED)
                .findFirst()
                .orElse(latest);
    }

    /** True when a valid, not-yet-enabled version newer than the effective version is installed. */
    private static boolean updateAvailable(
            List<? extends InstalledPackageRecord> versions, InstalledPackageRecord effective) {
        return versions.stream()
                .anyMatch(record -> record.validationStatus() == ValidationStatus.VALID
                        && record.lifecycleStatus() != LifecycleStatus.ENABLED
                        && CatalogServiceOrder.ASC.compare(record.version(), effective.version()) > 0);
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

        private static final CatalogServiceOrder DESC = new CatalogServiceOrder(false);
        private static final CatalogServiceOrder ASC = new CatalogServiceOrder(true);

        private final boolean ascending;

        private CatalogServiceOrder(boolean ascending) {
            this.ascending = ascending;
        }

        @Override
        public int compare(String left, String right) {
            int order;
            try {
                order = SemVer.parse(left).compareTo(SemVer.parse(right));
            } catch (IllegalArgumentException e) {
                order = left.compareTo(right);
            }
            return ascending ? order : -order;
        }
    }
}

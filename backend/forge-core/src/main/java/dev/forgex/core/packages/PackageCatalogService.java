package dev.forgex.core.packages;

import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Read-side catalog over installed packages. Summaries reflect the version that is actually in
 * effect — the enabled version when one exists, otherwise the latest non-tombstoned version — plus
 * how many versions are installed and whether a newer valid disabled version awaits enabling
 * (package update UX). Default listings contain enabled versions only (ADR-014).
 *
 * <p>V2.0 private catalogs: a {@link PackageVisibility#PRIVATE} version is visible only to the
 * account that imported it and to administrators; enabling a private version publishes it to the
 * shared organization catalog (the {@link PackageLifecycleService} does the flip).
 */
public class PackageCatalogService {

    private static final int MAX_IDS = 200;

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    /** Curated (featured) package ids (V2.2); empty unless an administrator curates packages. */
    private final java.util.function.Supplier<CuratedPackages> curated;

    public PackageCatalogService(
            ProviderPackageRepository providerPackageRepository, TemplatePackageRepository templatePackageRepository) {
        this(providerPackageRepository, templatePackageRepository, CuratedPackages::disabled);
    }

    public PackageCatalogService(
            ProviderPackageRepository providerPackageRepository,
            TemplatePackageRepository templatePackageRepository,
            java.util.function.Supplier<CuratedPackages> curated) {
        this.providerRepository = providerPackageRepository;
        this.templateRepository = templatePackageRepository;
        this.curated = curated == null ? CuratedPackages::disabled : curated;
    }

    /** Who is reading the catalog: local mode and administrators see the whole catalog (V2.0). */
    public record CatalogViewer(String username, boolean administrator) {

        public static CatalogViewer localOperator() {
            return new CatalogViewer(null, true);
        }

        public boolean canSee(InstalledPackageRecord record) {
            return administrator
                    || record.visibility() == PackageVisibility.SHARED
                    || (username != null && username.equals(record.installedBy()));
        }
    }

    /** One private package version owned by the viewer (the member's private catalog). */
    public record PackageSubmission(
            PackageType type,
            String instanceId,
            String packageId,
            String version,
            String name,
            ValidationStatus validationStatus,
            LifecycleStatus lifecycleStatus,
            TrustLevel trustLevel,
            PackageVisibility visibility,
            String installedBy,
            Instant createdAt) {}

    public Page<TemplateSummary> listTemplates(
            PageRequest request, String projectKind, String buildSystem, String q, CatalogViewer viewer) {
        return listTemplates(request, projectKind, buildSystem, q, null, null, viewer);
    }

    /**
     * Template catalog with optional discovery filters (V2.2): {@code publisher} and
     * {@code license} match the manifest metadata exactly; {@code deprecated} (true/false) keeps
     * only deprecated or only active packages. Metadata filters are applied after the SQL filters
     * so totals stay exact, then the result is paged in memory.
     */
    public Page<TemplateSummary> listTemplates(
            PageRequest request,
            String projectKind,
            String buildSystem,
            String q,
            String publisher,
            String license,
            CatalogViewer viewer) {
        return listTemplates(request, projectKind, buildSystem, q, publisher, license, null, null, viewer);
    }

    /**
     * Template catalog with discovery filters plus the V2.2 curated filter: {@code curatedOnly}
     * (true = only curated, false = only uncurated, null = all). Curated packages sort first.
     */
    public Page<TemplateSummary> listTemplates(
            PageRequest request,
            String projectKind,
            String buildSystem,
            String q,
            String publisher,
            String license,
            Boolean curatedOnly,
            CatalogViewer viewer) {
        return listTemplates(request, projectKind, buildSystem, q, publisher, license, curatedOnly, null, viewer);
    }

    /**
     * Template catalog with the V2.2 discovery filters plus {@code tag} (exact discovery tag from
     * the manifest, matched case-insensitively); curated packages sort first.
     */
    public Page<TemplateSummary> listTemplates(
            PageRequest request,
            String projectKind,
            String buildSystem,
            String q,
            String publisher,
            String license,
            Boolean curatedOnly,
            String tag,
            CatalogViewer viewer) {
        CuratedPackages curation = curated.get();
        List<TemplateSummary> all = allTemplateIds(projectKind, buildSystem, q).stream()
                .map(id -> visibleTemplateVersions(id, viewer))
                .map(versions -> toTemplateSummary(versions, curation))
                .flatMap(Optional::stream)
                .filter(summary -> matchesMetadata(summary.metadata(), publisher, license, tag))
                .filter(summary -> curatedOnly == null || summary.curated() == curatedOnly)
                .sorted(TEMPLATE_CURATED_FIRST)
                .toList();
        return pageOf(all, request);
    }

    public Page<ProviderSummary> listProviders(
            PageRequest request, String category, String capability, String q, CatalogViewer viewer) {
        return listProviders(request, category, capability, q, null, null, viewer);
    }

    /** Provider catalog with optional discovery filters (V2.2), see {@link #listTemplates}. */
    public Page<ProviderSummary> listProviders(
            PageRequest request,
            String category,
            String capability,
            String q,
            String publisher,
            String license,
            CatalogViewer viewer) {
        return listProviders(request, category, capability, q, publisher, license, null, null, viewer);
    }

    /** Provider catalog with discovery filters plus the V2.2 curated filter; curated sort first. */
    public Page<ProviderSummary> listProviders(
            PageRequest request,
            String category,
            String capability,
            String q,
            String publisher,
            String license,
            Boolean curatedOnly,
            CatalogViewer viewer) {
        return listProviders(request, category, capability, q, publisher, license, curatedOnly, null, viewer);
    }

    /** Provider catalog with the V2.2 discovery filters plus the {@code tag} filter, see above. */
    public Page<ProviderSummary> listProviders(
            PageRequest request,
            String category,
            String capability,
            String q,
            String publisher,
            String license,
            Boolean curatedOnly,
            String tag,
            CatalogViewer viewer) {
        CuratedPackages curation = curated.get();
        List<ProviderSummary> all = allProviderIds(category, capability, q).stream()
                .map(id -> visibleProviderVersions(id, viewer))
                .map(versions -> toProviderSummary(versions, curation))
                .flatMap(Optional::stream)
                .filter(summary -> matchesMetadata(summary.metadata(), publisher, license, tag))
                .filter(summary -> curatedOnly == null || summary.curated() == curatedOnly)
                .sorted(PROVIDER_CURATED_FIRST)
                .toList();
        return pageOf(all, request);
    }

    /** Curated packages first; ties keep package id order for deterministic paging. */
    private static final Comparator<TemplateSummary> TEMPLATE_CURATED_FIRST = Comparator.comparing(
                    (TemplateSummary summary) -> !summary.curated())
            .thenComparing(TemplateSummary::packageId);

    private static final Comparator<ProviderSummary> PROVIDER_CURATED_FIRST = Comparator.comparing(
                    (ProviderSummary summary) -> !summary.curated())
            .thenComparing(ProviderSummary::packageId);

    private List<String> allTemplateIds(String projectKind, String buildSystem, String q) {
        List<String> ids = new ArrayList<>();
        int page = 1;
        while (true) {
            Page<String> result = templateRepository.listPackageIds(
                    new PageRequest(page, MAX_IDS), projectKind, buildSystem, q, true);
            ids.addAll(result.items());
            if (page >= result.totalPages() || result.items().isEmpty()) {
                return ids;
            }
            page++;
        }
    }

    private List<String> allProviderIds(String category, String capability, String q) {
        List<String> ids = new ArrayList<>();
        int page = 1;
        while (true) {
            Page<String> result =
                    providerRepository.listPackageIds(new PageRequest(page, MAX_IDS), category, capability, q, true);
            ids.addAll(result.items());
            if (page >= result.totalPages() || result.items().isEmpty()) {
                return ids;
            }
            page++;
        }
    }

    private static boolean matchesMetadata(PackageMetadata metadata, String publisher, String license, String tag) {
        if (publisher != null && !publisher.isBlank() && !publisher.strip().equals(metadata.publisherId())) {
            return false;
        }
        if (license != null && !license.isBlank() && !license.strip().equalsIgnoreCase(metadata.license())) {
            return false;
        }
        if (tag != null && !tag.isBlank()) {
            String wanted = tag.strip().toLowerCase(java.util.Locale.ROOT);
            return metadata.tags().stream().anyMatch(existing -> existing.equalsIgnoreCase(wanted));
        }
        return true;
    }

    private static <T> Page<T> pageOf(List<T> all, PageRequest request) {
        int from = Math.min(request.offset(), all.size());
        int to = Math.min(from + request.size(), all.size());
        return Page.of(new ArrayList<>(all.subList(from, to)), request, all.size());
    }

    public List<PackageVersionView> templateVersions(String packageId, CatalogViewer viewer) {
        return visibleTemplateVersions(packageId, viewer).stream()
                .map(PackageCatalogService::toVersionView)
                .sorted(Comparator.comparing(PackageVersionView::version, CatalogServiceOrder.DESC))
                .toList();
    }

    public List<PackageVersionView> providerVersions(String packageId, CatalogViewer viewer) {
        return visibleProviderVersions(packageId, viewer).stream()
                .map(PackageCatalogService::toVersionView)
                .sorted(Comparator.comparing(PackageVersionView::version, CatalogServiceOrder.DESC))
                .toList();
    }

    /**
     * Private versions visible to the viewer: all of them for administrators, otherwise the ones
     * the viewer submitted. Newest first.
     */
    public List<PackageSubmission> privateSubmissions(CatalogViewer viewer) {
        List<PackageSubmission> submissions = new ArrayList<>();
        if (viewer.administrator()) {
            for (String packageId : providerRepository
                    .listPackageIds(new PageRequest(1, MAX_IDS), null, null, null, false)
                    .items()) {
                addPrivate(PackageType.PROVIDER, providerRepository.listVersions(packageId), submissions);
            }
            for (String packageId : templateRepository
                    .listPackageIds(new PageRequest(1, MAX_IDS), null, null, null, false)
                    .items()) {
                addPrivate(PackageType.TEMPLATE, templateRepository.listVersions(packageId), submissions);
            }
        } else if (viewer.username() != null) {
            addPrivate(PackageType.PROVIDER, providerRepository.listByInstalledBy(viewer.username()), submissions);
            addPrivate(PackageType.TEMPLATE, templateRepository.listByInstalledBy(viewer.username()), submissions);
        }
        submissions.sort(Comparator.comparing(PackageSubmission::createdAt).reversed());
        return List.copyOf(submissions);
    }

    private static void addPrivate(
            PackageType type, List<? extends InstalledPackageRecord> versions, List<PackageSubmission> target) {
        for (InstalledPackageRecord record : versions) {
            if (record.visibility() != PackageVisibility.PRIVATE) {
                continue;
            }
            target.add(new PackageSubmission(
                    type,
                    record.instanceId(),
                    record.packageId(),
                    record.version(),
                    record.name(),
                    record.validationStatus(),
                    record.lifecycleStatus(),
                    record.trustLevel(),
                    record.visibility(),
                    record.installedBy(),
                    record.createdAt()));
        }
    }

    private List<TemplatePackageRecord> visibleTemplateVersions(String packageId, CatalogViewer viewer) {
        return templateRepository.listVersions(packageId).stream()
                .filter(viewer::canSee)
                .toList();
    }

    private List<ProviderPackageRecord> visibleProviderVersions(String packageId, CatalogViewer viewer) {
        return providerRepository.listVersions(packageId).stream()
                .filter(viewer::canSee)
                .toList();
    }

    private static Optional<TemplateSummary> toTemplateSummary(
            List<TemplatePackageRecord> versions, CuratedPackages curation) {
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
                updateAvailable(versions, record),
                PackageMetadata.from(record),
                curation.isCurated(PackageType.TEMPLATE, record.packageId())));
    }

    private static Optional<ProviderSummary> toProviderSummary(
            List<ProviderPackageRecord> versions, CuratedPackages curation) {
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
                updateAvailable(versions, record),
                PackageMetadata.from(record),
                curation.isCurated(PackageType.PROVIDER, record.packageId())));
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
                record.visibility(),
                record.installedBy(),
                manifest.path("compatibility"),
                manifest.path("migrations").isArray()
                        ? manifest.get("migrations")
                        : Json.mapper().createArrayNode(),
                PackageMetadata.from(record),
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

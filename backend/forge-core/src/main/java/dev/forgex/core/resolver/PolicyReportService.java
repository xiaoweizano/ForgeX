package dev.forgex.core.resolver;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.CompatibilityCatalog;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.InstalledPackageRecord;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TemplatePackageRecord;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.shared.PageRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Policy compliance report (V2.1): evaluates the organization package policy (ADR-028/029) against
 * what a new resolution could actually pick — the enabled template/provider versions and every
 * artifact pinned in the active compatibility catalog — using the same {@link PackagePolicy}
 * checks the resolver applies, so the report and resolution diagnostics agree.
 */
public class PolicyReportService {

    private static final int MAX_IDS = 200;

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final CompatibilityCatalogRepository catalogRepository;
    private final PlatformSettingRepository settingRepository;
    private final Clock clock;

    public PolicyReportService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            CompatibilityCatalogRepository catalogRepository,
            PlatformSettingRepository settingRepository,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.catalogRepository = catalogRepository;
        this.settingRepository = settingRepository;
        this.clock = clock;
    }

    /** One evaluated package version or catalog dependency. {@code code}/{@code reason} are null when approved. */
    public record Item(
            String kind, String id, String version, String license, boolean approved, String code, String reason) {}

    public record Summary(int total, int approved, int blocked) {}

    public record PolicyReport(
            boolean policyEnabled,
            String catalogVersion,
            Instant generatedAt,
            Summary providers,
            Summary templates,
            Summary dependencies,
            List<Item> items,
            List<Item> violations) {}

    public PolicyReport report() {
        PackagePolicy policy = PackagePolicy.parse(settingRepository.findAll());
        CompatibilityCatalog catalog = activeCatalog();
        List<Item> items = new ArrayList<>();

        providerRepository.listPackageIds(new PageRequest(1, MAX_IDS), null, null, null, false).items().stream()
                .sorted()
                .forEach(packageId -> providerRepository.listVersions(packageId).stream()
                        .filter(PolicyReportService::resolvable)
                        .forEach(record -> items.add(evaluateProvider(policy, record))));
        templateRepository.listPackageIds(new PageRequest(1, MAX_IDS), null, null, null, false).items().stream()
                .sorted()
                .forEach(packageId -> templateRepository.listVersions(packageId).stream()
                        .filter(PolicyReportService::resolvable)
                        .forEach(record -> items.add(evaluateTemplate(policy, record))));
        catalog.artifacts().values().stream()
                .sorted(Comparator.comparing(CompatibilityCatalog.ArtifactPin::key))
                .forEach(pin -> items.add(evaluateDependency(policy, pin)));

        List<Item> violations = items.stream().filter(item -> !item.approved()).toList();
        return new PolicyReport(
                policy.enabled(),
                catalog.catalogVersion(),
                clock.instant(),
                summarize(items, "provider"),
                summarize(items, "template"),
                summarize(items, "dependency"),
                List.copyOf(items),
                violations);
    }

    private static boolean resolvable(InstalledPackageRecord record) {
        return record.lifecycleStatus() == LifecycleStatus.ENABLED
                && record.validationStatus() == ValidationStatus.VALID;
    }

    private static Item evaluateProvider(PackagePolicy policy, ProviderPackageRecord record) {
        PackagePolicy.Decision decision = policy.checkProvider(record.packageId(), record.version());
        if (decision.approved()) {
            decision = policy.checkLicense(record.license(), "Provider", record.packageId());
        }
        return new Item(
                "provider",
                record.packageId(),
                record.version(),
                record.license(),
                decision.approved(),
                decision.code(),
                decision.reason());
    }

    private static Item evaluateTemplate(PackagePolicy policy, TemplatePackageRecord record) {
        PackagePolicy.Decision decision = policy.checkTemplate(record.packageId(), record.version());
        if (decision.approved()) {
            decision = policy.checkLicense(record.license(), "Template", record.packageId());
        }
        return new Item(
                "template",
                record.packageId(),
                record.version(),
                record.license(),
                decision.approved(),
                decision.code(),
                decision.reason());
    }

    private static Item evaluateDependency(PackagePolicy policy, CompatibilityCatalog.ArtifactPin pin) {
        PackagePolicy.Decision decision =
                policy.checkDependency(pin.key(), pin.version(), pin.coordinates(), pin.license());
        return new Item(
                "dependency",
                pin.key(),
                pin.version(),
                pin.license(),
                decision.approved(),
                decision.code(),
                decision.reason());
    }

    private static Summary summarize(List<Item> items, String kind) {
        int total = 0;
        int blocked = 0;
        for (Item item : items) {
            if (kind.equals(item.kind())) {
                total++;
                if (!item.approved()) {
                    blocked++;
                }
            }
        }
        return new Summary(total, total - blocked, blocked);
    }

    private CompatibilityCatalog activeCatalog() {
        return catalogRepository
                .findActive()
                .map(stored -> CatalogParsers.parseCompatibility(Json.parseJson(stored.contentJson())))
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "No active compatibility catalog is loaded."));
    }
}

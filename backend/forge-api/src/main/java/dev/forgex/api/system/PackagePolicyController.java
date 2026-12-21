package dev.forgex.api.system;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.CompatibilityCatalog;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.resolver.PackagePolicy;
import dev.forgex.core.resolver.PolicyReportService;
import dev.forgex.core.resolver.VersionRange;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization package policy (V2.0/V2.1): an administrator declares which providers, templates and
 * catalogued dependencies — with version ranges — resolutions may use, plus the allowed dependency
 * and package licenses. Settings are stored as {@code policy.approved.*} and
 * {@code policy.allowed-license.<id>} and enforced by the resolver on every resolution. An empty
 * allowlist means that dimension is unrestricted.
 */
@RestController
@RequestMapping("/api/v1/settings/package-policy")
@Tag(name = "Settings")
public class PackagePolicyController {

    private static final Pattern PACKAGE_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+$");
    private static final Pattern CATALOG_KEY_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9._-]{0,127}$");
    private static final Pattern LICENSE_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9.+\\-]{0,63}$");

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final CompatibilityCatalogRepository catalogRepository;
    private final PlatformSettingRepository settingRepository;
    private final PolicyReportService reportService;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PackagePolicyController(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            CompatibilityCatalogRepository catalogRepository,
            PlatformSettingRepository settingRepository,
            PolicyReportService reportService,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.catalogRepository = catalogRepository;
        this.settingRepository = settingRepository;
        this.reportService = reportService;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record PolicyDto(
            boolean enabled,
            Map<String, String> providers,
            Map<String, String> templates,
            Map<String, String> dependencies,
            List<String> allowedLicenses) {}

    public record UpdatePolicyRequest(
            Map<String, String> providers,
            Map<String, String> templates,
            Map<String, String> dependencies,
            List<String> allowedLicenses) {}

    @GetMapping
    @Operation(summary = "Read the organization package policy")
    public ApiEnvelope<PolicyDto> get(HttpServletRequest request) {
        return ApiEnvelope.ok(toDto(PackagePolicy.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    @GetMapping("/report")
    @Operation(
            summary = "Policy compliance report",
            description =
                    "Evaluates the policy with the resolver checks against the enabled template/provider versions and every artifact pinned in the active compatibility catalog.")
    public ApiEnvelope<PolicyReportService.PolicyReport> report(HttpServletRequest request) {
        return ApiEnvelope.ok(reportService.report(), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the organization package policy (administrator only)",
            description = "Every package id must be installed, every dependency key must exist in the active"
                    + " compatibility catalog, and every value is a version range (*, exact, wildcard, ^, ~ or a"
                    + " comparator set). Empty collections clear that dimension of the policy.")
    public ApiEnvelope<PolicyDto> update(
            @RequestBody(required = false) UpdatePolicyRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        Map<String, String> providers = validatePackages(body.providers(), true);
        Map<String, String> templates = validatePackages(body.templates(), false);
        Map<String, String> dependencies = validateDependencies(body.dependencies());
        List<String> licenses = validateLicenses(body.allowedLicenses());

        PackagePolicy existing = PackagePolicy.parse(settingRepository.findAll());
        existing.providers().keySet().forEach(packageId -> {
            if (!providers.containsKey(packageId)) {
                settingRepository.delete(PackagePolicy.PROVIDER_PREFIX + packageId);
            }
        });
        existing.templates().keySet().forEach(packageId -> {
            if (!templates.containsKey(packageId)) {
                settingRepository.delete(PackagePolicy.TEMPLATE_PREFIX + packageId);
            }
        });
        existing.dependencies().keySet().forEach(catalogKey -> {
            if (!dependencies.containsKey(catalogKey)) {
                settingRepository.delete(PackagePolicy.DEPENDENCY_PREFIX + catalogKey);
            }
        });
        // Licenses are keyed by identifier: replace the whole set (cheap and avoids case variants).
        existing.allowedLicenses().forEach(license -> settingRepository.delete(PackagePolicy.LICENSE_PREFIX + license));

        providers.forEach(
                (packageId, range) -> settingRepository.put(PackagePolicy.PROVIDER_PREFIX + packageId, range));
        templates.forEach(
                (packageId, range) -> settingRepository.put(PackagePolicy.TEMPLATE_PREFIX + packageId, range));
        dependencies.forEach(
                (catalogKey, range) -> settingRepository.put(PackagePolicy.DEPENDENCY_PREFIX + catalogKey, range));
        licenses.forEach(license -> settingRepository.put(PackagePolicy.LICENSE_PREFIX + license, license));

        audit(request, providers, templates, dependencies, licenses);
        return ApiEnvelope.ok(toDto(PackagePolicy.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    private Map<String, String> validatePackages(Map<String, String> input, boolean provider) {
        Map<String, String> validated = new LinkedHashMap<>();
        if (input == null) {
            return validated;
        }
        String kind = provider ? "provider" : "template";
        input.forEach((packageId, range) -> {
            if (packageId == null || !PACKAGE_ID_PATTERN.matcher(packageId).matches()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED, "Invalid " + kind + " package id '" + packageId + "'.");
            }
            boolean installed = provider
                    ? !providerRepository.listVersions(packageId).isEmpty()
                    : !templateRepository.listVersions(packageId).isEmpty();
            if (!installed) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Unknown " + kind + " package '" + packageId + "' (no installed versions).");
            }
            validated.put(packageId, validatedRange(packageId, range));
        });
        return validated;
    }

    private Map<String, String> validateDependencies(Map<String, String> input) {
        Map<String, String> validated = new LinkedHashMap<>();
        if (input == null) {
            return validated;
        }
        CompatibilityCatalog catalog = activeCatalog();
        input.forEach((catalogKey, range) -> {
            if (catalogKey == null || !CATALOG_KEY_PATTERN.matcher(catalogKey).matches()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED, "Invalid compatibility-catalog key '" + catalogKey + "'.");
            }
            if (catalog.artifact(catalogKey).isEmpty()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Unknown compatibility-catalog key '" + catalogKey + "' (catalog " + catalog.catalogVersion()
                                + ").");
            }
            validated.put(catalogKey, validatedRange(catalogKey, range));
        });
        return validated;
    }

    private static List<String> validateLicenses(List<String> input) {
        List<String> validated = new ArrayList<>();
        if (input == null) {
            return validated;
        }
        for (String license : input) {
            if (license == null || !LICENSE_PATTERN.matcher(license.strip()).matches()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED, "Invalid license identifier '" + license + "'.");
            }
            String normalized = license.strip();
            if (validated.stream().noneMatch(item -> item.equalsIgnoreCase(normalized))) {
                validated.add(normalized);
            }
        }
        validated.sort((left, right) -> left.toLowerCase(Locale.ROOT).compareTo(right.toLowerCase(Locale.ROOT)));
        return validated;
    }

    private static String validatedRange(String subject, String range) {
        if (range == null || range.isBlank()) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED,
                    "A version range is required for '" + subject + "' (use '*' for any version).");
        }
        try {
            VersionRange.parse(range.strip());
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED, "Invalid version range for '" + subject + "': " + range + ".");
        }
        return range.strip();
    }

    private CompatibilityCatalog activeCatalog() {
        return catalogRepository
                .findActive()
                .map(stored -> CatalogParsers.parseCompatibility(Json.parseJson(stored.contentJson())))
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "No active compatibility catalog is loaded."));
    }

    private void requireAdministrator(HttpServletRequest request) {
        // Local mode has no account identity; the operator is the administrator (ADR-014).
        Object username = request.getAttribute("forgex.auth.username");
        if (username != null && !"ADMIN".equals(request.getAttribute("forgex.auth.role"))) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }

    private void audit(
            HttpServletRequest request,
            Map<String, String> providers,
            Map<String, String> templates,
            Map<String, String> dependencies,
            List<String> licenses) {
        Object actor = request.getAttribute("forgex.auth.username");
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.package-policy",
                actor == null ? "local-operator" : actor.toString(),
                "settings",
                "package-policy",
                Json.toJson(Map.of(
                        "providers", providers,
                        "templates", templates,
                        "dependencies", dependencies,
                        "allowedLicenses", licenses)),
                TraceContext.from(request),
                clock.instant()));
    }

    private static PolicyDto toDto(PackagePolicy policy) {
        return new PolicyDto(
                policy.enabled(),
                policy.providers(),
                policy.templates(),
                policy.dependencies(),
                policy.allowedLicenses());
    }
}

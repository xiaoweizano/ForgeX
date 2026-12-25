package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.CommunityReviewService;
import dev.forgex.core.packages.PackageCatalogService;
import dev.forgex.core.packages.PackageSubmissionService;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-side catalog endpoints over installed, enabled packages (ADR-014). */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Catalog")
public class PackageCatalogController {

    private static final Set<String> BUILD_SYSTEMS = Set.of("maven", "gradle", "npm", "pip", "go", "dotnet");
    /**
     * Fallback kinds when no compatibility catalog is active; the authoritative list comes from
     * the catalog's project families (V3.0, ADR-044).
     */
    private static final Set<String> DEFAULT_PROJECT_KINDS = Set.of(
            "java-basic",
            "java-multi-module",
            "spring-boot-web",
            "spring-boot-mybatis",
            "spring-boot-web-jpa",
            "spring-boot-jpa",
            "spring-boot-enterprise",
            "kotlin-gradle-service",
            "node-ts-service",
            "python-pytest-service",
            "go-http-service",
            "node-ts-event-service",
            "web-typescript-app",
            "dotnet-web-api");
    /** Families accepted before the active catalog loads; keeps validation available offline. */
    private static final Set<String> CATEGORIES = Set.of(
            "identity",
            "authorization",
            "data-access",
            "database",
            "cache",
            "system-foundation",
            "observability",
            "integration",
            "developer-productivity",
            "deployment");

    private static final Pattern CAPABILITY_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{0,63}$");
    private static final Pattern PACKAGE_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+$");
    private static final Pattern PUBLISHER_PATTERN = Pattern.compile("^[a-z][a-z0-9]*(\\.[a-z][a-z0-9-]*)+$");
    private static final Pattern LICENSE_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9.+\\-]{0,63}$");
    private static final Pattern TAG_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");

    private final PackageCatalogService catalogService;
    private final PackageSubmissionService submissionService;
    private final CommunityReviewService reviewService;
    private final dev.forgex.core.catalog.ports.CompatibilityCatalogRepository compatibilityRepository;
    private final PackageDtoMapper mapper;

    public PackageCatalogController(
            PackageCatalogService catalogService,
            PackageSubmissionService submissionService,
            CommunityReviewService reviewService,
            dev.forgex.core.catalog.ports.CompatibilityCatalogRepository compatibilityRepository,
            PackageDtoMapper mapper) {
        this.catalogService = catalogService;
        this.submissionService = submissionService;
        this.reviewService = reviewService;
        this.compatibilityRepository = compatibilityRepository;
        this.mapper = mapper;
    }

    /**
     * Project kinds accepted for {@code projectKind} filters: the active compatibility catalog's
     * project families (V3.0, ADR-044); the built-in Java + Kotlin families apply as fallback.
     */
    private Set<String> projectKinds() {
        Set<String> fromCatalog = compatibilityRepository
                .findActive()
                .map(stored -> dev.forgex.core.catalog.CatalogParsers.parseCompatibility(
                                dev.forgex.core.packages.Json.parseJson(stored.contentJson()))
                        .projectFamilies()
                        .keySet())
                .orElse(Set.of());
        return fromCatalog.isEmpty() ? DEFAULT_PROJECT_KINDS : fromCatalog;
    }

    @GetMapping("/templates")
    @Operation(summary = "List enabled template packages")
    public ApiEnvelope<PackageDtos.PageDto<PackageDtos.TemplateSummaryDto>> listTemplates(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String projectKind,
            @RequestParam(required = false) String buildSystem,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String publisher,
            @RequestParam(required = false) String license,
            @RequestParam(required = false) Boolean curated,
            @RequestParam(required = false) String tag,
            HttpServletRequest request) {
        validateChoice("projectKind", projectKind, projectKinds());
        validateChoice("buildSystem", buildSystem, BUILD_SYSTEMS);
        validateMetadataFilter(publisher, license, tag);
        PageRequest pageRequest = pageRequest(page, size);
        Page<dev.forgex.core.packages.TemplateSummary> result = catalogService.listTemplates(
                pageRequest, projectKind, buildSystem, q, publisher, license, curated, tag, viewer(request));
        var reviewStats = reviewService.statsFor(
                PackageType.TEMPLATE,
                result.items().stream()
                        .map(dev.forgex.core.packages.TemplateSummary::packageId)
                        .toList());
        List<PackageDtos.TemplateSummaryDto> items = result.items().stream()
                .map(summary -> mapper.toDto(summary, reviewStats.get(summary.packageId())))
                .toList();
        return ApiEnvelope.ok(
                new PackageDtos.PageDto<>(
                        items,
                        mapper.toPageMeta(result.number(), result.size(), result.totalItems(), result.totalPages())),
                TraceContext.from(request));
    }

    @GetMapping("/templates/{templateId}/versions")
    @Operation(summary = "List versions of a template package")
    public ApiEnvelope<PackageDtos.PageDto<PackageDtos.PackageVersionDto>> listTemplateVersions(
            @PathVariable String templateId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return versions(PackageType.TEMPLATE, templateId, page, size, request);
    }

    @GetMapping("/providers")
    @Operation(summary = "List enabled provider packages")
    public ApiEnvelope<PackageDtos.PageDto<PackageDtos.ProviderSummaryDto>> listProviders(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String capability,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String publisher,
            @RequestParam(required = false) String license,
            @RequestParam(required = false) Boolean curated,
            @RequestParam(required = false) String tag,
            HttpServletRequest request) {
        validateChoice("category", category, CATEGORIES);
        if (capability != null && !CAPABILITY_PATTERN.matcher(capability).matches()) {
            throw invalid("capability");
        }
        validateMetadataFilter(publisher, license, tag);
        PageRequest pageRequest = pageRequest(page, size);
        Page<dev.forgex.core.packages.ProviderSummary> result = catalogService.listProviders(
                pageRequest, category, capability, q, publisher, license, curated, tag, viewer(request));
        var reviewStats = reviewService.statsFor(
                PackageType.PROVIDER,
                result.items().stream()
                        .map(dev.forgex.core.packages.ProviderSummary::packageId)
                        .toList());
        List<PackageDtos.ProviderSummaryDto> items = result.items().stream()
                .map(summary -> mapper.toDto(summary, reviewStats.get(summary.packageId())))
                .toList();
        return ApiEnvelope.ok(
                new PackageDtos.PageDto<>(
                        items,
                        mapper.toPageMeta(result.number(), result.size(), result.totalItems(), result.totalPages())),
                TraceContext.from(request));
    }

    @GetMapping("/providers/{providerId}/versions")
    @Operation(summary = "List versions of a provider package")
    public ApiEnvelope<PackageDtos.PageDto<PackageDtos.PackageVersionDto>> listProviderVersions(
            @PathVariable String providerId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return versions(PackageType.PROVIDER, providerId, page, size, request);
    }

    private ApiEnvelope<PackageDtos.PageDto<PackageDtos.PackageVersionDto>> versions(
            PackageType type, String packageId, int page, int size, HttpServletRequest request) {
        if (!PACKAGE_ID_PATTERN.matcher(packageId).matches()) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "No installed " + type.apiName() + " with that id.");
        }
        PageRequest pageRequest = pageRequest(page, size);
        List<PackageDtos.PackageVersionDto> all = (type == PackageType.TEMPLATE
                        ? catalogService.templateVersions(packageId, viewer(request))
                        : catalogService.providerVersions(packageId, viewer(request)))
                .stream().map(mapper::toDto).toList();
        int from = Math.min(pageRequest.offset(), all.size());
        int to = Math.min(from + pageRequest.size(), all.size());
        List<PackageDtos.PackageVersionDto> slice = all.subList(from, to);
        long totalItems = all.size();
        int totalPages = (int) ((totalItems + pageRequest.size() - 1) / pageRequest.size());
        return ApiEnvelope.ok(
                new PackageDtos.PageDto<>(
                        slice, mapper.toPageMeta(pageRequest.number(), pageRequest.size(), totalItems, totalPages)),
                TraceContext.from(request));
    }

    @GetMapping("/packages/submissions")
    @Operation(
            summary = "List private package submissions",
            description = "Each member sees their own private submissions; administrators see every private"
                    + " version awaiting review. Private versions become shared when an administrator"
                    + " approves (enables) them.")
    public ApiEnvelope<List<PackageDtos.PackageSubmissionDto>> submissions(HttpServletRequest request) {
        return ApiEnvelope.ok(
                catalogService.privateSubmissions(viewer(request)).stream()
                        .map(mapper::toDto)
                        .toList(),
                TraceContext.from(request));
    }

    public record WithdrawRequest(String type, String id, String version) {}

    @org.springframework.web.bind.annotation.PostMapping("/packages/submissions/withdraw")
    @Operation(
            summary = "Withdraw a private package submission",
            description = "The submitting member may withdraw their own private, not yet approved version (logical"
                    + " tombstone). Approved versions belong to the shared catalog and require an administrator.")
    public ApiEnvelope<Void> withdraw(
            @org.springframework.web.bind.annotation.RequestBody(required = false) WithdrawRequest body,
            HttpServletRequest request) {
        if (body == null || body.type() == null || body.id() == null || body.version() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "type, id and version are required.");
        }
        PackageType type = switch (body.type()) {
            case "provider" -> PackageType.PROVIDER;
            case "template" -> PackageType.TEMPLATE;
            default ->
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "type must be 'provider' or 'template'.");
        };
        Object username = request.getAttribute("forgex.auth.username");
        submissionService.withdraw(
                type,
                body.id(),
                body.version(),
                username == null ? "local-operator" : username.toString(),
                TraceContext.from(request));
        return ApiEnvelope.ok(null, TraceContext.from(request));
    }

    private static PageRequest pageRequest(int page, int size) {
        try {
            return new PageRequest(page, size);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Page must be >= 1 and size between 1 and 200.");
        }
    }

    /** Server-mode members read the shared catalog plus their own private submissions; local mode sees all. */
    private static PackageCatalogService.CatalogViewer viewer(HttpServletRequest request) {
        Object username = request.getAttribute("forgex.auth.username");
        Object role = request.getAttribute("forgex.auth.role");
        if (username == null) {
            return PackageCatalogService.CatalogViewer.localOperator();
        }
        return new PackageCatalogService.CatalogViewer(username.toString(), "ADMIN".equals(role));
    }

    /** Publisher ids, license identifiers and discovery tags are plain bounded tokens (V2.2 discovery filters). */
    private static void validateMetadataFilter(String publisher, String license, String tag) {
        if (publisher != null
                && !publisher.isBlank()
                && !PUBLISHER_PATTERN.matcher(publisher.strip()).matches()) {
            throw invalid("publisher");
        }
        if (license != null
                && !license.isBlank()
                && !LICENSE_PATTERN.matcher(license.strip()).matches()) {
            throw invalid("license");
        }
        if (tag != null
                && !tag.isBlank()
                && !TAG_PATTERN.matcher(tag.strip().toLowerCase(Locale.ROOT)).matches()) {
            throw invalid("tag");
        }
    }

    private static void validateChoice(String field, String value, Set<String> allowed) {
        if (value != null && !allowed.contains(value.toLowerCase(Locale.ROOT))) {
            throw invalid(field);
        }
    }

    private static ForgeXException invalid(String field) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Unsupported filter value for '" + field + "'.");
    }
}

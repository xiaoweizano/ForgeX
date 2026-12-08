package dev.forgex.api.catalog;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Capability taxonomy from the active catalog. */
@RestController
@RequestMapping("/api/v1/capabilities")
@Tag(name = "Catalog")
public class CapabilityController {

    private static final Set<String> STATUSES = Set.of("active", "planned", "deprecated");
    private static final Set<String> DOMAINS = Set.of(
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

    private final CapabilityDefinitionRepository capabilityRepository;

    public CapabilityController(CapabilityDefinitionRepository capabilityRepository) {
        this.capabilityRepository = capabilityRepository;
    }

    @GetMapping
    @Operation(summary = "List capability definitions from the active catalog")
    public ApiEnvelope<PageDto> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String domain,
            HttpServletRequest request) {
        if (status != null && !STATUSES.contains(status)) {
            throw invalid("status");
        }
        if (domain != null && !DOMAINS.contains(domain)) {
            throw invalid("domain");
        }
        List<CapabilityDefinition> all = capabilityRepository.findAll().stream()
                .filter(definition -> status == null || status.equals(definition.status()))
                .filter(definition -> domain == null || domain.equals(definition.domain()))
                .toList();
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 200);
        int from = Math.min((safePage - 1) * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        long totalItems = all.size();
        int totalPages = (int) ((totalItems + safeSize - 1) / safeSize);
        List<CapabilityDto> items =
                all.subList(from, to).stream().map(this::toDto).toList();
        return ApiEnvelope.ok(
                new PageDto(items, new PageMeta(safePage, safeSize, totalItems, totalPages)),
                TraceContext.from(request));
    }

    private CapabilityDto toDto(CapabilityDefinition definition) {
        return new CapabilityDto(
                definition.id(),
                definition.name(),
                definition.description(),
                definition.domain(),
                definition.status(),
                definition.satisfaction(),
                new SelectionDto(definition.singlePrimary(), definition.allowSupporting()),
                definition.standardFeatures(),
                definition.baselineFeatures(),
                definition.release());
    }

    private static ForgeXException invalid(String field) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Unsupported filter value for '" + field + "'.");
    }

    record PageDto(List<CapabilityDto> items, PageMeta page) {}

    record PageMeta(int number, int size, long totalItems, int totalPages) {}

    record CapabilityDto(
            String id,
            String name,
            String description,
            String domain,
            String status,
            String satisfaction,
            SelectionDto selection,
            List<String> standardFeatures,
            List<String> baselineFeatures,
            String release) {}

    record SelectionDto(boolean singlePrimary, boolean allowSupporting) {}
}

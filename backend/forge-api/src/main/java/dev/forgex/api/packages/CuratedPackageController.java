package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.CuratedPackages;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Curated (featured) packages (V2.2): administrators mark installed package ids as curated; the
 * catalog then badges them, sorts them first and supports a {@code curated} filter. Stored as
 * {@code curated.package.provider.<id>} / {@code curated.package.template.<id>} settings.
 */
@RestController
@RequestMapping("/api/v1/settings/curated-packages")
@Tag(name = "Settings")
public class CuratedPackageController {

    private static final Pattern PACKAGE_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+$");

    private final PlatformSettingRepository settingRepository;
    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public CuratedPackageController(
            PlatformSettingRepository settingRepository,
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record CuratedDto(List<String> providers, List<String> templates) {}

    public record UpdateRequest(List<String> providers, List<String> templates) {}

    @GetMapping
    @Operation(summary = "List the curated (featured) packages")
    public ApiEnvelope<CuratedDto> get(HttpServletRequest request) {
        return ApiEnvelope.ok(toDto(CuratedPackages.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the curated package list (administrator only)",
            description = "Each package id must be installed. An empty list clears curation for that package type.")
    public ApiEnvelope<CuratedDto> update(
            @RequestBody(required = false) UpdateRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        List<String> providers = validate(body.providers(), true);
        List<String> templates = validate(body.templates(), false);

        CuratedPackages existing = CuratedPackages.parse(settingRepository.findAll());
        existing.providers().forEach(id -> {
            if (!providers.contains(id)) {
                settingRepository.delete(CuratedPackages.PROVIDER_PREFIX + id);
            }
        });
        existing.templates().forEach(id -> {
            if (!templates.contains(id)) {
                settingRepository.delete(CuratedPackages.TEMPLATE_PREFIX + id);
            }
        });
        providers.forEach(id -> settingRepository.put(CuratedPackages.PROVIDER_PREFIX + id, "true"));
        templates.forEach(id -> settingRepository.put(CuratedPackages.TEMPLATE_PREFIX + id, "true"));

        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.curated-packages",
                actor(request),
                "settings",
                "curated-packages",
                Json.toJson(Map.of("providers", providers, "templates", templates)),
                TraceContext.from(request),
                clock.instant()));
        return ApiEnvelope.ok(toDto(CuratedPackages.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    private List<String> validate(List<String> input, boolean provider) {
        List<String> validated = new ArrayList<>();
        if (input == null) {
            return validated;
        }
        String kind = provider ? "provider" : "template";
        for (String packageId : input) {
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
            if (!validated.contains(packageId)) {
                validated.add(packageId);
            }
        }
        validated.sort(java.util.Comparator.naturalOrder());
        return validated;
    }

    private static CuratedDto toDto(CuratedPackages curated) {
        List<String> providers = new ArrayList<>(curated.providers());
        providers.sort(java.util.Comparator.naturalOrder());
        List<String> templates = new ArrayList<>(curated.templates());
        templates.sort(java.util.Comparator.naturalOrder());
        return new CuratedDto(providers, templates);
    }

    private static void requireAdministrator(HttpServletRequest request) {
        // Local mode has no account identity; the operator is the administrator (ADR-014).
        Object username = request.getAttribute("forgex.auth.username");
        if (username != null && !"ADMIN".equals(request.getAttribute("forgex.auth.role"))) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }

    private static String actor(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.username");
        return value == null ? "local-operator" : value.toString();
    }
}

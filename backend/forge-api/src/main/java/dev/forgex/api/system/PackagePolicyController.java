package dev.forgex.api.system;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.resolver.PackagePolicy;
import dev.forgex.core.resolver.VersionRange;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization package policy (V2.0 "approved package policies"): an administrator declares which
 * packages — and which version ranges — resolutions may use. Settings are stored as
 * {@code policy.approved.provider.<packageId>} / {@code policy.approved.template.<packageId>} and
 * enforced by the resolver on every resolution. An empty allowlist for a package type means that
 * type is unrestricted.
 */
@RestController
@RequestMapping("/api/v1/settings/package-policy")
@Tag(name = "Settings")
public class PackagePolicyController {

    private static final Pattern PACKAGE_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+$");

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PackagePolicyController(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record PolicyDto(boolean enabled, Map<String, String> providers, Map<String, String> templates) {}

    public record UpdatePolicyRequest(Map<String, String> providers, Map<String, String> templates) {}

    @GetMapping
    @Operation(summary = "Read the organization package policy")
    public ApiEnvelope<PolicyDto> get(HttpServletRequest request) {
        return ApiEnvelope.ok(toDto(PackagePolicy.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the organization package policy (administrator only)",
            description = "Each package id must be installed and each value is a version range (*, exact, wildcard,"
                    + " ^, ~ or a comparator set). Empty maps clear the policy for that package type.")
    public ApiEnvelope<PolicyDto> update(
            @RequestBody(required = false) UpdatePolicyRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        Map<String, String> providers = validate(body.providers(), true);
        Map<String, String> templates = validate(body.templates(), false);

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
        providers.forEach(
                (packageId, range) -> settingRepository.put(PackagePolicy.PROVIDER_PREFIX + packageId, range));
        templates.forEach(
                (packageId, range) -> settingRepository.put(PackagePolicy.TEMPLATE_PREFIX + packageId, range));

        audit(request, providers, templates);
        return ApiEnvelope.ok(toDto(PackagePolicy.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    private Map<String, String> validate(Map<String, String> input, boolean provider) {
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
            if (range == null || range.isBlank()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "A version range is required for '" + packageId + "' (use '*' for any version).");
            }
            try {
                VersionRange.parse(range.strip());
            } catch (IllegalArgumentException e) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Invalid version range for '" + packageId + "': " + range + ".");
            }
            validated.put(packageId, range.strip());
        });
        return validated;
    }

    private void requireAdministrator(HttpServletRequest request) {
        // Local mode has no account identity; the operator is the administrator (ADR-014).
        Object username = request.getAttribute("forgex.auth.username");
        if (username != null && !"ADMIN".equals(request.getAttribute("forgex.auth.role"))) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
    }

    private void audit(HttpServletRequest request, Map<String, String> providers, Map<String, String> templates) {
        Object actor = request.getAttribute("forgex.auth.username");
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.package-policy",
                actor == null ? "local-operator" : actor.toString(),
                "settings",
                "package-policy",
                Json.toJson(Map.of("providers", providers, "templates", templates)),
                TraceContext.from(request),
                clock.instant()));
    }

    private static PolicyDto toDto(PackagePolicy policy) {
        return new PolicyDto(policy.enabled(), policy.providers(), policy.templates());
    }
}

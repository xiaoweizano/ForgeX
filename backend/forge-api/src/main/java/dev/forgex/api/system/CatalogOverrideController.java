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
import dev.forgex.core.catalog.CompatibilityCatalogOverrides;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization-level compatibility baseline (V2.0): an administrator may pin a catalogued artifact
 * to a different exact version without republishing the catalog. Overrides are stored as platform
 * settings ({@code catalog.artifact.<key>.version}) and applied by the resolver on top of the
 * active catalog; unknown keys are rejected.
 */
@RestController
@RequestMapping("/api/v1/settings/catalog-overrides")
@Tag(name = "Settings")
public class CatalogOverrideController {

    private static final String KEY_PREFIX = "catalog.artifact.";
    private static final String KEY_SUFFIX = ".version";
    private static final java.util.regex.Pattern EXACT_VERSION =
            java.util.regex.Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$");

    private final CompatibilityCatalogRepository catalogRepository;
    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public CatalogOverrideController(
            CompatibilityCatalogRepository catalogRepository,
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.catalogRepository = catalogRepository;
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record OverridesDto(String catalogVersion, Map<String, String> overrides) {}

    public record UpdateOverridesRequest(Map<String, String> overrides) {}

    @GetMapping
    @Operation(summary = "List the organization's catalog artifact version overrides")
    public ApiEnvelope<OverridesDto> list(HttpServletRequest request) {
        CompatibilityCatalog catalog = activeCatalog();
        Map<String, String> overrides = CompatibilityCatalogOverrides.parse(settingRepository.findAll());
        Map<String, String> known = new LinkedHashMap<>();
        overrides.forEach((key, version) -> {
            if (catalog.artifact(key).isPresent()) {
                known.put(key, version);
            }
        });
        return ApiEnvelope.ok(new OverridesDto(catalog.catalogVersion(), known), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the organization's catalog artifact version overrides (administrator only)",
            description = "Every key must exist in the active compatibility catalog and every version must be an"
                    + " exact version. An empty map clears all overrides.")
    public ApiEnvelope<OverridesDto> update(
            @RequestBody(required = false) UpdateOverridesRequest body, HttpServletRequest request) {
        if (body == null || body.overrides() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "An 'overrides' object is required.");
        }
        CompatibilityCatalog catalog = activeCatalog();
        for (Map.Entry<String, String> entry : body.overrides().entrySet()) {
            if (catalog.artifact(entry.getKey()).isEmpty()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED, "Unknown catalog artifact key '" + entry.getKey() + "'.");
            }
            String version = entry.getValue();
            if (version == null || !EXACT_VERSION.matcher(version).matches()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Override version for '" + entry.getKey() + "' must be an exact version, e.g. 3.5.16.");
            }
        }
        Map<String, String> existing = CompatibilityCatalogOverrides.parse(settingRepository.findAll());
        // Full desired state: drop removed keys, then write the remaining overrides.
        for (String key : existing.keySet()) {
            if (!body.overrides().containsKey(key)) {
                settingRepository.delete(KEY_PREFIX + key + KEY_SUFFIX);
            }
        }
        for (Map.Entry<String, String> entry : body.overrides().entrySet()) {
            settingRepository.put(KEY_PREFIX + entry.getKey() + KEY_SUFFIX, entry.getValue());
        }
        audit(request, body.overrides());
        Map<String, String> resulting = CompatibilityCatalogOverrides.parse(settingRepository.findAll());
        return ApiEnvelope.ok(new OverridesDto(catalog.catalogVersion(), resulting), TraceContext.from(request));
    }

    private CompatibilityCatalog activeCatalog() {
        return catalogRepository
                .findActive()
                .map(stored -> CatalogParsers.parseCompatibility(Json.parseJson(stored.contentJson())))
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "No active compatibility catalog is loaded."));
    }

    private void audit(HttpServletRequest request, Map<String, String> overrides) {
        Object actor = request.getAttribute("forgex.auth.username");
        Object role = request.getAttribute("forgex.auth.role");
        if (!"ADMIN".equals(role)) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Administrator role required.");
        }
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.catalog-overrides",
                actor == null ? "system" : actor.toString(),
                "settings",
                "catalog-overrides",
                Json.toJson(Map.of("overrides", overrides)),
                TraceContext.from(request),
                clock.instant()));
    }
}

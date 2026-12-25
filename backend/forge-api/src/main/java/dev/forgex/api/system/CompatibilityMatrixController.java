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
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.resolver.CompatibilityMatrix;
import dev.forgex.core.resolver.VersionRange;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization-level compatibility matrix (V2.1): organization bounds layered on the central
 * compatibility catalog — allowed Java versions, allowed build systems and accepted version ranges
 * for catalogued dependencies — enforced by the resolver. Built-in catalog pins and the V2.0
 * artifact overrides still decide which version exists; the matrix decides whether it is accepted.
 */
@RestController
@RequestMapping("/api/v1/settings/compatibility-matrix")
@Tag(name = "Settings")
public class CompatibilityMatrixController {

    private static final Pattern JAVA_PATTERN = Pattern.compile("^[0-9][0-9.]{0,15}$");
    private static final Set<String> BUILD_SYSTEMS = Set.of("maven", "gradle", "npm", "pip", "go", "dotnet");

    private final PlatformSettingRepository settingRepository;
    private final CompatibilityCatalogRepository catalogRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public CompatibilityMatrixController(
            PlatformSettingRepository settingRepository,
            CompatibilityCatalogRepository catalogRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.catalogRepository = catalogRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record ArtifactDto(String key, String version, String license, String orgRange, boolean compliant) {}

    public record MatrixDto(
            String catalogVersion,
            List<String> allowedJava,
            List<String> allowedBuildSystems,
            Map<String, String> dependencyRanges,
            List<String> blockedFamilies,
            List<ArtifactDto> artifacts) {}

    public record UpdateRequest(
            List<String> allowedJava,
            List<String> allowedBuildSystems,
            Map<String, String> dependencyRanges,
            List<String> blockedFamilies) {}

    @GetMapping
    @Operation(summary = "Read the organization compatibility matrix")
    public ApiEnvelope<MatrixDto> get(HttpServletRequest request) {
        return ApiEnvelope.ok(
                toDto(CompatibilityMatrix.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the organization compatibility matrix (administrator only)",
            description = "allowedJava holds Java versions (e.g. 21), allowedBuildSystems a subset of"
                    + " maven/gradle, and dependencyRanges maps compatibility-catalog keys to version ranges."
                    + " Empty collections clear that dimension.")
    public ApiEnvelope<MatrixDto> update(
            @RequestBody(required = false) UpdateRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        List<String> java = validateJava(body.allowedJava());
        List<String> builds = validateBuildSystems(body.allowedBuildSystems());
        CompatibilityCatalog catalog = activeCatalog();
        Map<String, String> ranges = validateRanges(body.dependencyRanges(), catalog);
        List<String> blockedFamilies = validateFamilies(body.blockedFamilies());

        CompatibilityMatrix existing = CompatibilityMatrix.parse(settingRepository.findAll());
        if (java.isEmpty()) {
            settingRepository.delete(CompatibilityMatrix.JAVA_KEY);
        } else {
            settingRepository.put(CompatibilityMatrix.JAVA_KEY, String.join(",", java));
        }
        if (builds.isEmpty()) {
            settingRepository.delete(CompatibilityMatrix.BUILD_SYSTEMS_KEY);
        } else {
            settingRepository.put(CompatibilityMatrix.BUILD_SYSTEMS_KEY, String.join(",", builds));
        }
        existing.blockedFamilies()
                .forEach(family -> settingRepository.delete(
                        CompatibilityMatrix.FAMILY_PREFIX + family + CompatibilityMatrix.FAMILY_SUFFIX));
        blockedFamilies.forEach(family -> settingRepository.put(
                CompatibilityMatrix.FAMILY_PREFIX + family + CompatibilityMatrix.FAMILY_SUFFIX, "true"));
        existing.dependencyRanges().keySet().forEach(catalogKey -> {
            if (!ranges.containsKey(catalogKey)) {
                settingRepository.delete(CompatibilityMatrix.DEPENDENCY_PREFIX + catalogKey);
            }
        });
        ranges.forEach((catalogKey, range) ->
                settingRepository.put(CompatibilityMatrix.DEPENDENCY_PREFIX + catalogKey, range));

        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.compatibility-matrix",
                actor(request),
                "settings",
                "compatibility-matrix",
                Json.toJson(Map.of(
                        "allowedJava", java,
                        "allowedBuildSystems", builds,
                        "dependencyRanges", ranges,
                        "blockedFamilies", blockedFamilies)),
                TraceContext.from(request),
                clock.instant()));
        return ApiEnvelope.ok(
                toDto(CompatibilityMatrix.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    private static final java.util.regex.Pattern FAMILY_PATTERN =
            java.util.regex.Pattern.compile("^[a-z][a-z0-9-]{0,63}$");

    /** Family ids are plain bounded tokens; they need not exist in the catalog yet (future families). */
    private static List<String> validateFamilies(List<String> input) {
        List<String> validated = new ArrayList<>();
        if (input == null) {
            return validated;
        }
        for (String value : input) {
            if (value == null || !FAMILY_PATTERN.matcher(value.strip()).matches()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Invalid project family id '" + value + "' (lowercase kebab token expected).");
            }
            String normalized = value.strip();
            if (!validated.contains(normalized)) {
                validated.add(normalized);
            }
        }
        validated.sort(Comparator.naturalOrder());
        return validated;
    }

    private static List<String> validateJava(List<String> input) {
        List<String> validated = new ArrayList<>();
        if (input == null) {
            return validated;
        }
        for (String value : input) {
            if (value == null || !JAVA_PATTERN.matcher(value.strip()).matches()) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Invalid Java version '" + value + "'.");
            }
            String normalized = value.strip();
            if (!validated.contains(normalized)) {
                validated.add(normalized);
            }
        }
        validated.sort(Comparator.naturalOrder());
        return validated;
    }

    private static List<String> validateBuildSystems(List<String> input) {
        List<String> validated = new ArrayList<>();
        if (input == null) {
            return validated;
        }
        for (String value : input) {
            String normalized = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
            if (!BUILD_SYSTEMS.contains(normalized)) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Unsupported build system '" + value + "'.");
            }
            if (!validated.contains(normalized)) {
                validated.add(normalized);
            }
        }
        validated.sort(Comparator.naturalOrder());
        return validated;
    }

    private static Map<String, String> validateRanges(Map<String, String> input, CompatibilityCatalog catalog) {
        Map<String, String> validated = new LinkedHashMap<>();
        if (input == null) {
            return validated;
        }
        input.forEach((catalogKey, range) -> {
            if (catalogKey == null || catalog.artifact(catalogKey).isEmpty()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Unknown compatibility-catalog key '" + catalogKey + "' (catalog " + catalog.catalogVersion()
                                + ").");
            }
            if (range == null || range.isBlank()) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "A version range is required for '" + catalogKey + "' (use '*' for any version).");
            }
            try {
                VersionRange.parse(range.strip());
            } catch (IllegalArgumentException e) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Invalid version range for '" + catalogKey + "': " + range + ".");
            }
            validated.put(catalogKey, range.strip());
        });
        return validated;
    }

    private MatrixDto toDto(CompatibilityMatrix matrix) {
        CompatibilityCatalog catalog = activeCatalog();
        List<ArtifactDto> artifacts = catalog.artifacts().values().stream()
                .sorted(Comparator.comparing(CompatibilityCatalog.ArtifactPin::key))
                .map(pin -> {
                    String range = matrix.dependencyRange(pin.key());
                    boolean compliant = range == null || CompatibilityMatrix.versionMatches(range, pin.version());
                    return new ArtifactDto(pin.key(), pin.version(), pin.license(), range, compliant);
                })
                .toList();
        return new MatrixDto(
                catalog.catalogVersion(),
                matrix.allowedJava(),
                matrix.allowedBuildSystems(),
                matrix.dependencyRanges(),
                matrix.blockedFamilies(),
                artifacts);
    }

    private CompatibilityCatalog activeCatalog() {
        return catalogRepository
                .findActive()
                .map(stored -> CatalogParsers.parseCompatibility(Json.parseJson(stored.contentJson())))
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "No active compatibility catalog is loaded."));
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

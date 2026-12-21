package dev.forgex.api.system;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.resolver.DependencyMirrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization dependency mirrors (V2.1): private Maven/Gradle repository mirrors declared by an
 * administrator as {@code mirror.repository.<id>} platform settings. Mirrors are frozen into new
 * generation plans and injected into the generated project's build files; existing plans stay
 * immutable.
 */
@RestController
@RequestMapping("/api/v1/settings/dependency-mirrors")
@Tag(name = "Settings")
public class DependencyMirrorController {

    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public DependencyMirrorController(
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record MirrorDto(String id, String url) {}

    public record UpdateRequest(List<MirrorDto> mirrors) {}

    @GetMapping
    @Operation(summary = "List the organization dependency mirrors")
    public ApiEnvelope<List<DependencyMirrors.Mirror>> list(HttpServletRequest request) {
        return ApiEnvelope.ok(
                DependencyMirrors.parse(settingRepository.findAll()).mirrors(), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the organization dependency mirrors (administrator only)",
            description = "Mirror ids must match ^[a-z0-9][a-z0-9-]{0,31}$ and URLs must be plain http(s) URLs"
                    + " without credentials, query strings or fragments. An empty list clears all mirrors.")
    public ApiEnvelope<List<DependencyMirrors.Mirror>> update(
            @RequestBody(required = false) UpdateRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null || body.mirrors() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A 'mirrors' array is required.");
        }
        if (body.mirrors().size() > DependencyMirrors.MAX_MIRRORS) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED,
                    "At most " + DependencyMirrors.MAX_MIRRORS + " dependency mirrors may be configured.");
        }
        List<MirrorDto> validated = new ArrayList<>();
        for (MirrorDto mirror : body.mirrors()) {
            if (mirror == null) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Mirror entries must not be null.");
            }
            String id = mirror.id() == null ? "" : mirror.id().strip();
            String url = mirror.url() == null ? "" : mirror.url().strip();
            if (!DependencyMirrors.validId(id)) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Invalid mirror id '" + mirror.id() + "'.");
            }
            if (!DependencyMirrors.validUrl(url)) {
                throw new ForgeXException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Mirror URL for '" + id + "' must be a plain http(s) URL without credentials, query or"
                                + " fragment.");
            }
            if (validated.stream().anyMatch(existing -> existing.id().equals(id))) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Duplicate mirror id '" + id + "'.");
            }
            validated.add(new MirrorDto(id, url));
        }
        validated.sort(Comparator.comparing(MirrorDto::id));

        DependencyMirrors existing = DependencyMirrors.parse(settingRepository.findAll());
        existing.mirrors().forEach(mirror -> {
            if (validated.stream().noneMatch(item -> item.id().equals(mirror.id()))) {
                settingRepository.delete(DependencyMirrors.PREFIX + mirror.id());
            }
        });
        validated.forEach(mirror -> settingRepository.put(DependencyMirrors.PREFIX + mirror.id(), mirror.url()));

        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.dependency-mirrors",
                actor(request),
                "settings",
                "dependency-mirrors",
                Json.toJson(Map.of("mirrors", validated)),
                TraceContext.from(request),
                clock.instant()));
        return ApiEnvelope.ok(
                DependencyMirrors.parse(settingRepository.findAll()).mirrors(), TraceContext.from(request));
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

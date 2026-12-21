package dev.forgex.api.packages;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.SigningPolicy;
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
 * Organization package signing policy (V2.1): whether imports must be signed and which publishers
 * are approved. Stored as {@code signing.required} / {@code signing.allowed-publishers} platform
 * settings and enforced by the import pipeline; built-in packages are exempt.
 */
@RestController
@RequestMapping("/api/v1/settings/package-signing")
@Tag(name = "Settings")
public class PackageSigningController {

    private static final Pattern PUBLISHER_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9]*(\\.[a-z][a-z0-9-]*)+$");

    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PackageSigningController(
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record PolicyDto(boolean required, List<String> allowedPublishers) {}

    public record UpdateRequest(Boolean required, List<String> allowedPublishers) {}

    @GetMapping
    @Operation(summary = "Read the organization package signing policy")
    public ApiEnvelope<PolicyDto> get(HttpServletRequest request) {
        return ApiEnvelope.ok(toDto(SigningPolicy.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the organization package signing policy (administrator only)",
            description = "required=true rejects unsigned imports; a non-empty allowedPublishers list restricts"
                    + " signed packages to those publishers.")
    public ApiEnvelope<PolicyDto> update(
            @RequestBody(required = false) UpdateRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        boolean required = Boolean.TRUE.equals(body.required());
        List<String> publishers = new ArrayList<>();
        if (body.allowedPublishers() != null) {
            for (String publisher : body.allowedPublishers()) {
                if (publisher == null
                        || !PUBLISHER_ID_PATTERN.matcher(publisher.strip()).matches()) {
                    throw new ForgeXException(
                            ApiErrorCode.VALIDATION_FAILED, "Invalid publisher id '" + publisher + "'.");
                }
                String normalized = publisher.strip();
                if (!publishers.contains(normalized)) {
                    publishers.add(normalized);
                }
            }
        }
        publishers.sort(java.util.Comparator.naturalOrder());
        settingRepository.put(SigningPolicy.REQUIRED_KEY, String.valueOf(required));
        if (publishers.isEmpty()) {
            settingRepository.delete(SigningPolicy.PUBLISHERS_KEY);
        } else {
            settingRepository.put(SigningPolicy.PUBLISHERS_KEY, String.join(",", publishers));
        }
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.package-signing",
                actor(request),
                "settings",
                "package-signing",
                Json.toJson(Map.of("required", required, "allowedPublishers", publishers)),
                TraceContext.from(request),
                clock.instant()));
        return ApiEnvelope.ok(toDto(SigningPolicy.parse(settingRepository.findAll())), TraceContext.from(request));
    }

    private static PolicyDto toDto(SigningPolicy policy) {
        return new PolicyDto(policy.required(), policy.allowedPublishers());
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

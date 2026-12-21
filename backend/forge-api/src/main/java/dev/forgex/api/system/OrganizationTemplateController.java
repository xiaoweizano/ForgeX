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
import dev.forgex.core.resolver.OrganizationTemplate;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Custom organization template files (V2.1): administrator-defined files every generated project
 * receives (rendered with the restricted FreeMarker renderer using the regular project model).
 * Frozen into new generation plans; existing plans stay immutable.
 */
@RestController
@RequestMapping("/api/v1/settings/organization-template")
@Tag(name = "Settings")
public class OrganizationTemplateController {

    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public OrganizationTemplateController(
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public record FileDto(String path, String content) {}

    public record TemplateDto(List<FileDto> files) {}

    public record UpdateRequest(List<FileDto> files) {}

    @GetMapping
    @Operation(summary = "Read the organization template files")
    public ApiEnvelope<TemplateDto> get(HttpServletRequest request) {
        OrganizationTemplate template = OrganizationTemplate.parse(settingRepository.findAll());
        List<FileDto> files = template.files().stream()
                .map(file -> new FileDto(file.path(), file.content()))
                .toList();
        return ApiEnvelope.ok(new TemplateDto(files), TraceContext.from(request));
    }

    @PutMapping
    @Operation(
            summary = "Replace the organization template files (administrator only)",
            description =
                    "Paths must be safe project-relative paths and must not collide with template/provider outputs;"
                            + " content is rendered as a restricted FreeMarker template with the project model. An empty list"
                            + " removes the organization template.")
    public ApiEnvelope<TemplateDto> update(
            @RequestBody(required = false) UpdateRequest body, HttpServletRequest request) {
        requireAdministrator(request);
        if (body == null || body.files() == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A 'files' array is required.");
        }
        List<OrganizationTemplate.FileTemplate> input = new ArrayList<>();
        for (FileDto file : body.files()) {
            if (file == null) {
                throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Template files must not be null.");
            }
            input.add(new OrganizationTemplate.FileTemplate(file.path(), file.content()));
        }
        OrganizationTemplate validated = OrganizationTemplate.validate(input);

        if (validated.enabled()) {
            settingRepository.put(OrganizationTemplate.SETTING_KEY, validated.toSettingValue());
        } else {
            settingRepository.delete(OrganizationTemplate.SETTING_KEY);
        }
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.organization-template",
                actor(request),
                "settings",
                "organization-template",
                Json.toJson(Map.of(
                        "files",
                        validated.files().stream()
                                .map(OrganizationTemplate.FileTemplate::path)
                                .toList())),
                TraceContext.from(request),
                clock.instant()));
        return ApiEnvelope.ok(
                new TemplateDto(validated.files().stream()
                        .map(file -> new FileDto(file.path(), file.content()))
                        .toList()),
                TraceContext.from(request));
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

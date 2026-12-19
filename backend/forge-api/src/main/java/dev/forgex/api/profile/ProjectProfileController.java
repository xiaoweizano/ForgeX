package dev.forgex.api.profile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.api.generation.ProjectSpecValidator;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.profile.ProjectProfile;
import dev.forgex.core.profile.ProjectProfileService;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Saved wizard profiles: named, validated project specifications. The specification document is
 * validated on every write; drafts and generations share the same schema (v1 additive API).
 * Profiles export to a versioned JSON document ({@code format: forgex.profile}) and import back
 * through the same spec validation as a direct save (Sprint 22, V1.1).
 */
@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Profiles")
public class ProjectProfileController {

    private static final Pattern PROFILE_ID_PATTERN = Pattern.compile("^[0-9A-HJKMNP-TV-Za-hjkmnp-tv-z]{26}$");

    /** Marker and version of the profile export document; unknown versions are rejected. */
    static final String EXPORT_FORMAT = "forgex.profile";

    static final int EXPORT_FORMAT_VERSION = 1;
    private static final long MAX_IMPORT_BYTES = 1024 * 1024;

    private final ProjectProfileService profileService;
    private final ProjectSpecValidator specValidator;
    private final ObjectMapper objectMapper;

    public ProjectProfileController(
            ProjectProfileService profileService, ProjectSpecValidator specValidator, ObjectMapper objectMapper) {
        this.profileService = profileService;
        this.specValidator = specValidator;
        this.objectMapper = objectMapper;
    }

    public record SaveProfileRequestDto(String name, JsonNode spec) {}

    public record ProfileSummaryDto(
            String id,
            String name,
            String templateId,
            String artifactId,
            String createdAt,
            String updatedAt,
            boolean shared) {}

    public record ProfileDto(
            String id, String name, JsonNode spec, String createdAt, String updatedAt, boolean shared) {}

    public record ProfilePageDto(List<ProfileSummaryDto> items, PageMetaDto page) {}

    public record PageMetaDto(int number, int size, long totalItems, int totalPages) {}

    @GetMapping
    @Operation(summary = "List saved project profiles")
    public ApiEnvelope<ProfilePageDto> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        PageRequest pageRequest = pageRequest(page, size);
        Page<ProjectProfile> result = profileService.listForUser(pageRequest, userId(request), isAdmin(request));
        List<ProfileSummaryDto> items =
                result.items().stream().map(this::toSummaryDto).toList();
        return ApiEnvelope.ok(
                new ProfilePageDto(
                        items,
                        new PageMetaDto(result.number(), result.size(), result.totalItems(), result.totalPages())),
                TraceContext.from(request));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Save a project profile")
    public ApiEnvelope<ProfileDto> create(@RequestBody SaveProfileRequestDto body, HttpServletRequest request) {
        String specJson = validatedSpecJson(body.spec());
        ProjectProfile profile = profileService.create(body.name(), specJson, userId(request));
        return ApiEnvelope.ok(toDto(profile), TraceContext.from(request));
    }

    @GetMapping("/{profileId}")
    @Operation(summary = "Get a project profile")
    public ApiEnvelope<ProfileDto> get(@PathVariable String profileId, HttpServletRequest request) {
        requireValidProfileId(profileId);
        return ApiEnvelope.ok(
                toDto(profileService.findByIdForUser(profileId, userId(request), isAdmin(request))),
                TraceContext.from(request));
    }

    @PutMapping("/{profileId}")
    @Operation(summary = "Update a project profile")
    public ApiEnvelope<ProfileDto> update(
            @PathVariable String profileId, @RequestBody SaveProfileRequestDto body, HttpServletRequest request) {
        requireValidProfileId(profileId);
        profileService.findByOwnerForUser(profileId, userId(request), isAdmin(request));
        String specJson = validatedSpecJson(body.spec());
        return ApiEnvelope.ok(
                toDto(profileService.update(profileId, body.name(), specJson)), TraceContext.from(request));
    }

    @DeleteMapping("/{profileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a project profile")
    public void delete(@PathVariable String profileId, HttpServletRequest request) {
        requireValidProfileId(profileId);
        profileService.deleteForUser(profileId, userId(request), isAdmin(request));
    }

    public record ShareProfileRequest(boolean shared) {}

    @PostMapping("/{profileId}/share")
    @Operation(summary = "Mark a profile as shared with, or private to, the team (owner or administrator)")
    public ApiEnvelope<ProfileDto> share(
            @PathVariable String profileId, @RequestBody ShareProfileRequest body, HttpServletRequest request) {
        requireValidProfileId(profileId);
        if (body == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A request body is required.");
        }
        return ApiEnvelope.ok(
                toDto(profileService.setShared(profileId, body.shared(), userId(request), isAdmin(request))),
                TraceContext.from(request));
    }

    public record CloneProfileRequest(String name) {}

    @PostMapping("/{profileId}/clone")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Clone a visible (own or shared) profile into a new draft owned by the caller")
    public ApiEnvelope<ProfileDto> clone(
            @PathVariable String profileId,
            @RequestBody(required = false) CloneProfileRequest body,
            HttpServletRequest request) {
        requireValidProfileId(profileId);
        return ApiEnvelope.ok(
                toDto(profileService.cloneForUser(
                        profileId, body == null ? null : body.name(), userId(request), isAdmin(request))),
                TraceContext.from(request));
    }

    /**
     * Exports a profile as a bare, versioned JSON document (not the API envelope) so the file can
     * be imported into any ForgeX instance without unwrapping.
     */
    @GetMapping("/{profileId}/export")
    @Operation(summary = "Export a project profile as a portable JSON document")
    public org.springframework.http.ResponseEntity<java.util.Map<String, Object>> export(
            @PathVariable String profileId, HttpServletRequest request) {
        requireValidProfileId(profileId);
        ProjectProfile profile = profileService.findByIdForUser(profileId, userId(request), isAdmin(request));
        java.util.Map<String, Object> document = new java.util.LinkedHashMap<>();
        document.put("format", EXPORT_FORMAT);
        document.put("formatVersion", EXPORT_FORMAT_VERSION);
        document.put("exportedAt", java.time.Instant.now().toString());
        document.put("name", profile.name());
        document.put("spec", parseSpec(profile.specJson()));
        String filename = "forgex-profile-" + profile.id() + ".json";
        String disposition = org.springframework.http.ContentDisposition.attachment()
                .filename(filename)
                .build()
                .toString();
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, disposition)
                .contentType(MediaType.APPLICATION_JSON)
                .body(document);
    }

    /** Imports an exported profile document. The spec passes the same validation as a direct save. */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Import a project profile from an exported JSON document",
            description = "Accepts a forgex.profile export document; the optional `name` request part overrides the"
                    + " name inside the document, which is useful when the original name already exists.")
    public ApiEnvelope<ProfileDto> importProfile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "name", required = false) String nameOverride,
            HttpServletRequest request) {
        if (file == null || file.isEmpty()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A profile export file is required.");
        }
        if (file.getSize() > MAX_IMPORT_BYTES) {
            throw new ForgeXException(ApiErrorCode.PAYLOAD_TOO_LARGE, "Profile exports are limited to 1 MiB.");
        }
        JsonNode document;
        try {
            document = objectMapper.readTree(file.getBytes());
        } catch (java.io.IOException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "The profile export file could not be read.");
        }
        if (document == null || !document.isObject()) {
            throw invalidExport("The file is not a JSON object.");
        }
        if (!EXPORT_FORMAT.equals(document.path("format").asText())) {
            throw invalidExport("The file is missing the forgex.profile format marker.");
        }
        if (document.path("formatVersion").asInt(-1) != EXPORT_FORMAT_VERSION) {
            throw invalidExport(
                    "Unknown export format version; this instance supports version " + EXPORT_FORMAT_VERSION + ".");
        }
        JsonNode specNode = document.path("spec");
        String specJson = validatedSpecJson(specNode.isMissingNode() ? null : specNode);
        String name = nameOverride != null && !nameOverride.isBlank()
                ? nameOverride
                : document.path("name").asText(null);
        ProjectProfile profile = profileService.create(name, specJson, userId(request));
        return ApiEnvelope.ok(toDto(profile), TraceContext.from(request));
    }

    /** The acting account id from the authenticated request; null in local mode. */
    private static String userId(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.userId");
        return value == null ? null : value.toString();
    }

    private static boolean isAdmin(HttpServletRequest request) {
        return "ADMIN".equals(request.getAttribute("forgex.auth.role"));
    }

    private static ForgeXException invalidExport(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }

    private String validatedSpecJson(JsonNode spec) {
        if (spec == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A project specification is required.");
        }
        JsonNode normalized = specValidator.validate(spec);
        return normalized.toString();
    }

    private ProfileSummaryDto toSummaryDto(ProjectProfile profile) {
        JsonNode spec = parseSpec(profile.specJson());
        return new ProfileSummaryDto(
                profile.id(),
                profile.name(),
                spec.path("template").path("id").asText(null),
                spec.path("project").path("artifactId").asText(null),
                profile.createdAt().toString(),
                profile.updatedAt().toString(),
                profile.shared());
    }

    private ProfileDto toDto(ProjectProfile profile) {
        return new ProfileDto(
                profile.id(),
                profile.name(),
                parseSpec(profile.specJson()),
                profile.createdAt().toString(),
                profile.updatedAt().toString(),
                profile.shared());
    }

    private JsonNode parseSpec(String specJson) {
        try {
            return objectMapper.readTree(specJson);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "Stored profile specification is unreadable.", e);
        }
    }

    private static PageRequest pageRequest(int page, int size) {
        try {
            return new PageRequest(page, size);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "Page must be >= 1 and size between 1 and 200.");
        }
    }

    private static void requireValidProfileId(String profileId) {
        if (!PROFILE_ID_PATTERN.matcher(profileId).matches()) {
            throw new ForgeXException(ApiErrorCode.NOT_FOUND, "Project profile not found.");
        }
    }
}

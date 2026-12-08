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

/**
 * Saved wizard profiles: named, validated project specifications. The specification document is
 * validated on every write; drafts and generations share the same schema (v1 additive API).
 */
@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Profiles")
public class ProjectProfileController {

    private static final Pattern PROFILE_ID_PATTERN = Pattern.compile("^[0-9A-HJKMNP-TV-Za-hjkmnp-tv-z]{26}$");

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
            String id, String name, String templateId, String artifactId, String createdAt, String updatedAt) {}

    public record ProfileDto(String id, String name, JsonNode spec, String createdAt, String updatedAt) {}

    public record ProfilePageDto(List<ProfileSummaryDto> items, PageMetaDto page) {}

    public record PageMetaDto(int number, int size, long totalItems, int totalPages) {}

    @GetMapping
    @Operation(summary = "List saved project profiles")
    public ApiEnvelope<ProfilePageDto> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        PageRequest pageRequest = pageRequest(page, size);
        Page<ProjectProfile> result = profileService.list(pageRequest);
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
        ProjectProfile profile = profileService.create(body.name(), specJson);
        return ApiEnvelope.ok(toDto(profile), TraceContext.from(request));
    }

    @GetMapping("/{profileId}")
    @Operation(summary = "Get a project profile")
    public ApiEnvelope<ProfileDto> get(@PathVariable String profileId, HttpServletRequest request) {
        requireValidProfileId(profileId);
        return ApiEnvelope.ok(toDto(profileService.findById(profileId)), TraceContext.from(request));
    }

    @PutMapping("/{profileId}")
    @Operation(summary = "Update a project profile")
    public ApiEnvelope<ProfileDto> update(
            @PathVariable String profileId, @RequestBody SaveProfileRequestDto body, HttpServletRequest request) {
        requireValidProfileId(profileId);
        String specJson = validatedSpecJson(body.spec());
        return ApiEnvelope.ok(
                toDto(profileService.update(profileId, body.name(), specJson)), TraceContext.from(request));
    }

    @DeleteMapping("/{profileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a project profile")
    public void delete(@PathVariable String profileId) {
        requireValidProfileId(profileId);
        profileService.delete(profileId);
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
                profile.updatedAt().toString());
    }

    private ProfileDto toDto(ProjectProfile profile) {
        return new ProfileDto(
                profile.id(),
                profile.name(),
                parseSpec(profile.specJson()),
                profile.createdAt().toString(),
                profile.updatedAt().toString());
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

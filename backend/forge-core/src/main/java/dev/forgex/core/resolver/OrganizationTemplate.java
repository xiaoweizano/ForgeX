package dev.forgex.core.resolver;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.Json;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Custom organization template files (V2.1): administrator-defined files every generated project
 * receives (standard CODEOWNERS, license notes, org README fragments…). Content is rendered with
 * the restricted renderer using the regular project model, frozen into the generation plan and
 * written into the generated project; colliding with a template/provider output blocks the plan.
 * Stored as the {@code organization-template} platform setting.
 */
public record OrganizationTemplate(List<FileTemplate> files) {

    public static final String SETTING_KEY = "organization-template";
    public static final int MAX_FILES = 20;
    public static final int MAX_PATH_LENGTH = 512;
    public static final int MAX_CONTENT_CHARS = 32_768;
    public static final int MAX_TOTAL_CHARS = 131_072;
    private static final int MAX_SEGMENT_LENGTH = 255;

    public record FileTemplate(String path, String content) {}

    public OrganizationTemplate {
        files = List.copyOf(files == null ? List.of() : files);
    }

    public static OrganizationTemplate disabled() {
        return new OrganizationTemplate(List.of());
    }

    /** Parses stored settings; malformed documents yield an empty (disabled) template. */
    public static OrganizationTemplate parse(Map<String, String> settings) {
        if (settings == null) {
            return disabled();
        }
        String stored = settings.get(SETTING_KEY);
        if (stored == null || stored.isBlank()) {
            return disabled();
        }
        try {
            JsonNode root = Json.parseJson(stored);
            List<FileTemplate> files = new ArrayList<>();
            for (JsonNode node : root.path("files")) {
                String path = node.path("path").asText("");
                String content = node.path("content").asText("");
                if (!path.isBlank() && pathValid(path) && !content.isBlank() && files.size() < MAX_FILES) {
                    if (files.stream().noneMatch(existing -> existing.path().equals(path))) {
                        files.add(new FileTemplate(path, content));
                    }
                }
            }
            return new OrganizationTemplate(files);
        } catch (RuntimeException e) {
            return disabled();
        }
    }

    /** Serializes the template into the platform setting value (sorted by path for determinism). */
    public String toSettingValue() {
        List<FileTemplate> sorted = new ArrayList<>(files);
        sorted.sort(java.util.Comparator.comparing(FileTemplate::path));
        return CanonicalJson.serialize(Json.mapper().valueToTree(Map.of("files", sorted)));
    }

    public boolean enabled() {
        return !files.isEmpty();
    }

    /** Validates and returns a normalized copy (files sorted by path). */
    public static OrganizationTemplate validate(List<FileTemplate> input) {
        if (input == null) {
            return disabled();
        }
        if (input.size() > MAX_FILES) {
            throw invalid("At most " + MAX_FILES + " organization template files may be configured.");
        }
        Set<String> seen = new HashSet<>();
        int totalChars = 0;
        List<FileTemplate> files = new ArrayList<>(input.size());
        for (FileTemplate file : input) {
            if (file == null) {
                throw invalid("Organization template files must not be null.");
            }
            String path = file.path() == null ? "" : file.path().strip();
            String content = file.content() == null ? "" : file.content();
            if (!pathValid(path)) {
                throw invalid("Invalid organization template path '" + file.path() + "'.");
            }
            if (!seen.add(path)) {
                throw invalid("Duplicate organization template path '" + path + "'.");
            }
            if (content.isBlank()) {
                throw invalid("Organization template file '" + path + "' has no content.");
            }
            if (content.length() > MAX_CONTENT_CHARS) {
                throw invalid(
                        "Organization template file '" + path + "' exceeds " + MAX_CONTENT_CHARS + " characters.");
            }
            totalChars += content.length();
            if (totalChars > MAX_TOTAL_CHARS) {
                throw invalid("Organization template content exceeds " + MAX_TOTAL_CHARS + " characters in total.");
            }
            files.add(new FileTemplate(path, content));
        }
        files.sort(java.util.Comparator.comparing(FileTemplate::path));
        return new OrganizationTemplate(files);
    }

    /** Relative, forward-slash path with safe segments (matches the generator's output rules). */
    public static boolean pathValid(String path) {
        if (path == null || path.isBlank() || path.length() > MAX_PATH_LENGTH) {
            return false;
        }
        if (path.startsWith("/") || path.endsWith("/") || path.contains("\\") || path.contains("//")) {
            return false;
        }
        for (String segment : path.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..") || segment.length() > MAX_SEGMENT_LENGTH) {
                return false;
            }
            for (int i = 0; i < segment.length(); i++) {
                char ch = segment.charAt(i);
                boolean ok = (ch >= 'a' && ch <= 'z')
                        || (ch >= 'A' && ch <= 'Z')
                        || (ch >= '0' && ch <= '9')
                        || ch == '.'
                        || ch == '_'
                        || ch == '-';
                if (!ok) {
                    return false;
                }
            }
        }
        return true;
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }
}

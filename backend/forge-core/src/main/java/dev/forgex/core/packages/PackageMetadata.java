package dev.forgex.core.packages;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * Catalog discovery metadata derived from an installed package's manifest (V2.2): license, signing
 * publisher identity, deprecation status and discovery tags. All fields are optional; manifests
 * without these declarations yield a metadata record with nulls / an empty tag list.
 */
public record PackageMetadata(
        String license,
        String publisherId,
        String deprecationStatus,
        String deprecationMessage,
        String replacementId,
        List<String> tags) {

    public PackageMetadata {
        tags = List.copyOf(tags == null ? List.of() : tags);
    }

    /** Backwards-compatible constructor without tags (empty tag list). */
    public PackageMetadata(
            String license,
            String publisherId,
            String deprecationStatus,
            String deprecationMessage,
            String replacementId) {
        this(license, publisherId, deprecationStatus, deprecationMessage, replacementId, List.of());
    }

    public static PackageMetadata from(InstalledPackageRecord record) {
        JsonNode manifest = Json.parseJson(record.manifestJson());
        JsonNode deprecation = manifest.path("deprecation");
        String status = deprecation.isObject() ? textOrNull(deprecation, "status") : null;
        String message = deprecation.isObject() ? textOrNull(deprecation, "message") : null;
        String replacement = deprecation.isObject() ? textOrNull(deprecation, "replacementId") : null;
        JsonNode signing = manifest.path("signing");
        String publisherId = signing.isObject() ? textOrNull(signing, "publisherId") : null;
        List<String> tags = manifest.path("tags").isArray() ? Json.stringList(manifest.path("tags")) : List.of();
        return new PackageMetadata(record.license(), publisherId, status, message, replacement, tags);
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }

    /** True when the manifest declares a deprecation or retirement status. */
    public boolean deprecated() {
        return deprecationStatus != null;
    }
}

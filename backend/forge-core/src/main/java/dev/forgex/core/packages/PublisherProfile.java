package dev.forgex.core.packages;

import java.time.Instant;
import java.util.Objects;

/**
 * Publisher profile (V2.2): the public identity of a package publisher — a reverse-DNS publisher id
 * (matching the manifest {@code signing.publisherId}) with a display name, description, homepage
 * and contact email. Stored as a {@code publisher.profile.<publisherId>} platform setting; the
 * directory view combines it with the registered signing key and the packages it publishes.
 */
public record PublisherProfile(
        String publisherId,
        String displayName,
        String description,
        String homepage,
        String contactEmail,
        Instant updatedAt,
        String updatedBy) {

    public PublisherProfile {
        Objects.requireNonNull(publisherId, "publisherId");
        Objects.requireNonNull(displayName, "displayName");
        description = description == null ? "" : description;
        homepage = homepage == null ? "" : homepage;
        contactEmail = contactEmail == null ? "" : contactEmail;
        Objects.requireNonNull(updatedAt, "updatedAt");
        updatedBy = updatedBy == null ? "system" : updatedBy;
    }

    /** The administrator-authored part of a publisher profile (PUT body). */
    public record Definition(String displayName, String description, String homepage, String contactEmail) {}
}

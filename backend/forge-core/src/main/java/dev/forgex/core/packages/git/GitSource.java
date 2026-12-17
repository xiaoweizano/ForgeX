package dev.forgex.core.packages.git;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A validated Git source location: repository URL plus the pinned full commit SHA (ADR-015).
 *
 * <p>Only {@code https://} (network) and {@code file://} (local repositories; local runtime mode
 * only) schemes are accepted, embedded credentials are rejected so URLs stay safe to store in
 * provenance and audit records, and the revision must be a full 40- or 64-hex commit SHA — a
 * branch or tag name would not pin immutable content.
 */
public record GitSource(String repositoryUrl, String commit) {

    private static final Pattern SHA_1 = Pattern.compile("^[0-9a-f]{40}$");
    private static final Pattern SHA_256 = Pattern.compile("^[0-9a-f]{64}$");

    public GitSource {
        Objects.requireNonNull(repositoryUrl, "repositoryUrl");
        Objects.requireNonNull(commit, "commit");
    }

    public static GitSource parse(String repositoryUrl, String commit, boolean allowFileScheme) {
        String normalizedUrl = requireText(repositoryUrl, "A repository URL is required.");
        String normalizedCommit =
                requireText(commit, "A commit SHA is required.").toLowerCase(Locale.ROOT);

        URI uri;
        try {
            uri = new URI(normalizedUrl);
        } catch (java.net.URISyntaxException e) {
            throw invalid("The repository URL is not a valid URI: " + normalizedUrl);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        switch (scheme) {
            case "https" -> {
                if (uri.getHost() == null || uri.getHost().isBlank()) {
                    throw invalid("An https repository URL must include a host.");
                }
            }
            case "file" -> {
                if (!allowFileScheme) {
                    throw invalid("file:// repositories can only be imported in local runtime mode. Server mode"
                            + " accepts https:// repositories and package ZIP uploads.");
                }
                if (uri.getPath() == null || uri.getPath().isBlank()) {
                    throw invalid("A file:// repository URL must include an absolute path.");
                }
            }
            case "http" ->
                throw invalid(
                        "http:// repositories are not accepted; use https:// so the source cannot be tampered with in transit.");
            case "" -> throw invalid("The repository URL must include a scheme (https:// or file://).");
            default ->
                throw invalid("The repository URL scheme '" + scheme + "' is not supported. Use https://"
                        + (allowFileScheme ? " or file://" : "") + ".");
        }
        if (uri.getUserInfo() != null) {
            throw invalid("The repository URL must not embed credentials (user:password@host). Configure a"
                    + " credential helper for the service user instead; embedded credentials would be"
                    + " stored in provenance and audit records.");
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw invalid("The repository URL must not contain a query or fragment.");
        }
        if (!SHA_1.matcher(normalizedCommit).matches()
                && !SHA_256.matcher(normalizedCommit).matches()) {
            throw invalid("The commit must be a full 40- or 64-character hexadecimal SHA. Resolve the branch or"
                    + " tag first (git rev-parse <ref>) and pin that commit.");
        }
        return new GitSource(normalizedUrl, normalizedCommit);
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
        }
        return value.strip();
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }
}

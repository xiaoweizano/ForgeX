package dev.forgex.repository.migration;

import java.util.Objects;
import java.util.regex.Pattern;

/** One versioned SQL migration available on the classpath or provided by tests. */
public record Migration(int version, String label, String description, String resource, String sql, String checksum) {

    private static final Pattern LABEL_PATTERN = Pattern.compile("^[0-9]{3,}$");
    private static final Pattern CHECKSUM_PATTERN = Pattern.compile("^[a-f0-9]{64}$");

    public Migration {
        if (version < 1) {
            throw new IllegalArgumentException("Migration version must be positive");
        }
        Objects.requireNonNull(label, "label");
        if (!LABEL_PATTERN.matcher(label).matches()) {
            throw new IllegalArgumentException("Migration label must contain at least three digits");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Migration description must not be blank");
        }
        if (resource == null || resource.isBlank()) {
            throw new IllegalArgumentException("Migration resource must not be blank");
        }
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("Migration SQL must not be blank");
        }
        if (checksum == null || !CHECKSUM_PATTERN.matcher(checksum).matches()) {
            throw new IllegalArgumentException("Migration checksum must be a lower-case SHA-256 hex value");
        }
    }
}

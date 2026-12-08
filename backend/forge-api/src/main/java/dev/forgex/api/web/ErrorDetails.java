package dev.forgex.api.web;

import java.util.List;
import java.util.Objects;

/** Structured error payload carried by {@code data} in error envelopes. */
public record ErrorDetails(List<FieldViolation> violations) {

    public ErrorDetails {
        if (violations != null) {
            violations = List.copyOf(violations);
        }
    }

    /** One request field validation failure. Messages never echo sensitive values. */
    public record FieldViolation(String field, String message) {

        public FieldViolation {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(message, "message");
        }
    }
}

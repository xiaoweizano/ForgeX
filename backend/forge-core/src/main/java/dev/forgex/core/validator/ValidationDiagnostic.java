package dev.forgex.core.validator;

import java.util.Objects;

/**
 * One diagnostic from the package validation pipeline.
 *
 * <p>{@code field} is a package-relative locator (JSON pointer or archive path), never a server
 * filesystem path.
 */
public record ValidationDiagnostic(
        String code, ValidationSeverity severity, String field, String message, String remediation) {

    public ValidationDiagnostic {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
        if (field != null && field.isBlank()) {
            field = null;
        }
        if (remediation != null && remediation.isBlank()) {
            remediation = null;
        }
    }

    public static ValidationDiagnostic error(String code, String field, String message) {
        return new ValidationDiagnostic(code, ValidationSeverity.ERROR, field, message, null);
    }

    public static ValidationDiagnostic error(String code, String field, String message, String remediation) {
        return new ValidationDiagnostic(code, ValidationSeverity.ERROR, field, message, remediation);
    }

    public static ValidationDiagnostic warning(String code, String field, String message) {
        return new ValidationDiagnostic(code, ValidationSeverity.WARNING, field, message, null);
    }

    public static ValidationDiagnostic warning(String code, String field, String message, String remediation) {
        return new ValidationDiagnostic(code, ValidationSeverity.WARNING, field, message, remediation);
    }

    public boolean isError() {
        return severity == ValidationSeverity.ERROR;
    }
}

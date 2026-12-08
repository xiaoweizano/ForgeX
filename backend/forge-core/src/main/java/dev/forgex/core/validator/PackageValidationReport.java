package dev.forgex.core.validator;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Collected diagnostics of a validation run. */
public record PackageValidationReport(List<ValidationDiagnostic> diagnostics) {

    public PackageValidationReport {
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
    }

    public static PackageValidationReport empty() {
        return new PackageValidationReport(List.of());
    }

    public PackageValidationReport with(ValidationDiagnostic diagnostic) {
        var combined = new java.util.ArrayList<>(diagnostics);
        combined.add(diagnostic);
        combined.sort(Comparator.comparing(ValidationDiagnostic::severity)
                .thenComparing(ValidationDiagnostic::code)
                .thenComparing(d -> d.field() == null ? "" : d.field()));
        return new PackageValidationReport(combined);
    }

    public PackageValidationReport withAll(List<ValidationDiagnostic> additional) {
        var combined = new java.util.ArrayList<>(diagnostics);
        combined.addAll(additional);
        combined.sort(Comparator.comparing(ValidationDiagnostic::severity)
                .thenComparing(ValidationDiagnostic::code)
                .thenComparing(d -> d.field() == null ? "" : d.field()));
        return new PackageValidationReport(combined);
    }

    public boolean hasErrors() {
        return diagnostics.stream().anyMatch(ValidationDiagnostic::isError);
    }
}

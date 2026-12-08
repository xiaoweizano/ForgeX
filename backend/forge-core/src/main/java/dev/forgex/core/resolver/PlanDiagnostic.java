package dev.forgex.core.resolver;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** One resolver diagnostic; severities and codes follow {@code specs/RESOLVER_RULES.md}. */
public record PlanDiagnostic(
        String code,
        Severity severity,
        String message,
        String impact,
        String remediation,
        List<RelatedSelection> relatedSelections) {

    public enum Severity {
        BLOCKED,
        WARNING,
        INFO
    }

    public PlanDiagnostic {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
        if (impact != null && impact.isBlank()) {
            impact = null;
        }
        if (remediation != null && remediation.isBlank()) {
            remediation = null;
        }
        relatedSelections = List.copyOf(relatedSelections == null ? List.of() : relatedSelections);
    }

    public static PlanDiagnostic blocked(String code, String message, String remediation, RelatedSelection... related) {
        return new PlanDiagnostic(code, Severity.BLOCKED, message, null, remediation, List.of(related));
    }

    public static PlanDiagnostic blocked(String code, String message, String impact, String remediation) {
        return new PlanDiagnostic(code, Severity.BLOCKED, message, impact, remediation, List.of());
    }

    public static PlanDiagnostic blocked(
            String code, String message, String impact, String remediation, List<RelatedSelection> related) {
        return new PlanDiagnostic(code, Severity.BLOCKED, message, impact, remediation, related);
    }

    public static PlanDiagnostic blocked(
            String code, String message, String impact, String remediation, RelatedSelection related) {
        return blocked(code, message, impact, remediation, List.of(related));
    }

    public static PlanDiagnostic warning(
            String code, String message, String impact, String remediation, RelatedSelection... related) {
        return new PlanDiagnostic(code, Severity.WARNING, message, impact, remediation, List.of(related));
    }

    public static PlanDiagnostic warning(
            String code, String message, String impact, String remediation, List<RelatedSelection> related) {
        return new PlanDiagnostic(code, Severity.WARNING, message, impact, remediation, related);
    }

    public static PlanDiagnostic warning(
            String code, String message, String impact, String remediation, RelatedSelection related) {
        return warning(code, message, impact, remediation, List.of(related));
    }

    public static PlanDiagnostic info(String code, String message, RelatedSelection... related) {
        return new PlanDiagnostic(code, Severity.INFO, message, null, null, List.of(related));
    }

    public record RelatedSelection(String capability, String providerId, String templateId) {

        public static RelatedSelection provider(String capability, String providerId) {
            return new RelatedSelection(capability, providerId, null);
        }

        public static RelatedSelection template(String templateId) {
            return new RelatedSelection(null, null, templateId);
        }
    }

    public static List<PlanDiagnostic> sorted(List<PlanDiagnostic> diagnostics) {
        List<PlanDiagnostic> sorted = new ArrayList<>(diagnostics);
        sorted.sort((left, right) -> {
            int bySeverity = left.severity().ordinal() - right.severity().ordinal();
            if (bySeverity != 0) {
                return bySeverity;
            }
            int byCode = left.code().compareTo(right.code());
            if (byCode != 0) {
                return byCode;
            }
            return left.message().compareTo(right.message());
        });
        return List.copyOf(sorted);
    }
}

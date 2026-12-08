package dev.forgex.core.generator;

import dev.forgex.core.resolver.PlanDiagnostic;
import java.util.List;
import java.util.Objects;

/** Raised when a plan cannot be rendered; carries the structured reason. */
public class GenerationException extends RuntimeException {

    public enum Kind {
        BLOCKED,
        FAILED
    }

    private final Kind kind;
    private final transient List<PlanDiagnostic> diagnostics;

    public GenerationException(Kind kind, List<PlanDiagnostic> diagnostics) {
        super(diagnostics.isEmpty() ? "Generation failed." : diagnostics.get(0).message());
        this.kind = Objects.requireNonNull(kind, "kind");
        this.diagnostics = List.copyOf(diagnostics);
    }

    public static GenerationException blocked(String code, String message, String remediation) {
        return new GenerationException(Kind.BLOCKED, List.of(PlanDiagnostic.blocked(code, message, remediation)));
    }

    public static GenerationException failed(String code, String message) {
        return new GenerationException(Kind.FAILED, List.of(PlanDiagnostic.blocked(code, message, null)));
    }

    public Kind kind() {
        return kind;
    }

    public List<PlanDiagnostic> diagnostics() {
        return diagnostics;
    }
}

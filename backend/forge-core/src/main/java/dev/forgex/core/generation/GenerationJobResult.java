package dev.forgex.core.generation;

import dev.forgex.core.resolver.PlanDiagnostic;
import java.util.List;
import java.util.Objects;

/** Service-level result of create/lookup: job, diagnostics, artifact and plan hash. */
public record GenerationJobResult(
        GenerationJobRecord job,
        List<PlanDiagnostic> diagnostics,
        boolean idempotent,
        GeneratedArtifactRecord artifact,
        String planHash) {

    public GenerationJobResult {
        Objects.requireNonNull(job, "job");
        diagnostics = List.copyOf(diagnostics == null ? List.of() : diagnostics);
    }
}

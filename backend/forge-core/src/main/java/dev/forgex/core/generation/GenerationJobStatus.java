package dev.forgex.core.generation;

/** Lifecycle states of a generation job (mirrors the API contract). */
public enum GenerationJobStatus {
    CREATED,
    RESOLVING,
    PLANNED,
    RENDERING,
    PACKAGING,
    COMPLETED,
    BLOCKED,
    FAILED,
    CANCELLED
}

package dev.forgex.core.build;

/** Build verification state machine (ADR-016). */
public enum BuildVerificationStatus {
    REQUESTED,
    RUNNING,
    PASSED,
    FAILED,
    TIMED_OUT,
    CANCELLED,
    REJECTED
}

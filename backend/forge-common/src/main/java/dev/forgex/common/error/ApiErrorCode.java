package dev.forgex.common.error;

/** Stable machine-readable API error codes with their HTTP status mapping. */
public enum ApiErrorCode {
    OK("OK", 200, "OK"),
    ACCEPTED("ACCEPTED", 202, "Accepted"),
    VALIDATION_FAILED("VALIDATION_FAILED", 400, "Request validation failed."),
    BAD_REQUEST("BAD_REQUEST", 400, "The request is invalid."),
    UNAUTHORIZED("UNAUTHORIZED", 401, "Authentication is required."),
    FORBIDDEN("FORBIDDEN", 403, "You are not allowed to perform this operation."),
    NOT_FOUND("NOT_FOUND", 404, "The requested resource was not found."),
    METHOD_NOT_ALLOWED("METHOD_NOT_ALLOWED", 405, "The HTTP method is not supported."),
    CONFLICT("CONFLICT", 409, "The request conflicts with the current state."),
    GENERATION_BLOCKED("GENERATION_BLOCKED", 409, "Generation is blocked by resolver diagnostics."),
    PACKAGE_INVALID("PACKAGE_INVALID", 409, "The package failed validation."),
    PACKAGE_VERSION_IMMUTABLE("PACKAGE_VERSION_IMMUTABLE", 409, "Package versions are immutable after installation."),
    ARTIFACT_EXPIRED("ARTIFACT_EXPIRED", 410, "The generated artifact has expired."),
    PAYLOAD_TOO_LARGE("PAYLOAD_TOO_LARGE", 413, "The request payload exceeds the configured limit."),
    UNSUPPORTED_MEDIA_TYPE("UNSUPPORTED_MEDIA_TYPE", 415, "The content type is not supported."),
    RATE_LIMITED("RATE_LIMITED", 429, "Too many requests."),
    INTERNAL_ERROR("INTERNAL_ERROR", 500, "An unexpected error occurred."),
    SERVER_MODE_NOT_READY(
            "SERVER_MODE_NOT_READY", 503, "Server mode requires authentication, which is not configured yet."),
    BUILD_VERIFICATION_UNAVAILABLE("BUILD_VERIFICATION_UNAVAILABLE", 503, "Build verification is not available."),
    GIT_SOURCE_UNAVAILABLE("GIT_SOURCE_UNAVAILABLE", 503, "The Git source could not be fetched."),
    REGISTRY_UNAVAILABLE("REGISTRY_UNAVAILABLE", 503, "The package registry could not be reached."),
    AI_NOT_CONFIGURED("AI_NOT_CONFIGURED", 503, "No AI endpoint is configured; ask an administrator to add one."),
    AI_UNAVAILABLE("AI_UNAVAILABLE", 503, "The AI endpoint could not be reached."),
    AI_SUGGESTION_MALFORMED("AI_SUGGESTION_MALFORMED", 502, "The AI endpoint did not return a valid suggestion."),
    STORAGE_UNAVAILABLE("STORAGE_UNAVAILABLE", 503, "Storage is not available."),
    DATABASE_UNAVAILABLE("DATABASE_UNAVAILABLE", 503, "The database is not available.");

    private final String code;
    private final int httpStatus;
    private final String defaultMessage;

    ApiErrorCode(String code, int httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public String code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}

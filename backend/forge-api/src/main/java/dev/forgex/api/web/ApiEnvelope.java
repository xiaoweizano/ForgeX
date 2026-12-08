package dev.forgex.api.web;

import dev.forgex.common.error.ApiErrorCode;
import java.util.Objects;

/** Uniform API response envelope: {@code {code, message, data, traceId}}. */
public record ApiEnvelope<T>(String code, String message, T data, String traceId) {

    public ApiEnvelope {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(traceId, "traceId");
        if (code.isBlank() || message.isBlank() || traceId.isBlank()) {
            throw new IllegalArgumentException("Envelope code, message and traceId must not be blank");
        }
    }

    public static <T> ApiEnvelope<T> ok(T data, String traceId) {
        return new ApiEnvelope<>(ApiErrorCode.OK.code(), "OK", data, traceId);
    }

    public static <T> ApiEnvelope<T> accepted(T data, String traceId) {
        return new ApiEnvelope<>(ApiErrorCode.ACCEPTED.code(), "Accepted", data, traceId);
    }

    public static <T> ApiEnvelope<T> error(ApiErrorCode code, T data, String traceId) {
        return new ApiEnvelope<>(code.code(), code.defaultMessage(), data, traceId);
    }

    public static <T> ApiEnvelope<T> error(ApiErrorCode code, String message, T data, String traceId) {
        return new ApiEnvelope<>(code.code(), message, data, traceId);
    }
}

package dev.forgex.common.error;

import java.util.Objects;

/**
 * Application exception carrying a stable API code.
 *
 * <p>{@code message} is treated as safe for clients. Internal causes are logged server-side and are
 * never serialized into API responses.
 */
public class ForgeXException extends RuntimeException {

    private final ApiErrorCode code;
    private final transient Object details;

    public ForgeXException(ApiErrorCode code) {
        this(code, code.defaultMessage(), null, null);
    }

    public ForgeXException(ApiErrorCode code, String message) {
        this(code, message, null, null);
    }

    public ForgeXException(ApiErrorCode code, String message, Object details) {
        this(code, message, details, null);
    }

    public ForgeXException(ApiErrorCode code, String message, Throwable cause) {
        this(code, message, null, cause);
    }

    public ForgeXException(ApiErrorCode code, String message, Object details, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
        this.code = Objects.requireNonNull(code, "code");
        this.details = details;
    }

    public ApiErrorCode code() {
        return code;
    }

    public Object details() {
        return details;
    }
}

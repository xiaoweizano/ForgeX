package dev.forgex.api.web;

import dev.forgex.api.web.ErrorDetails.FieldViolation;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Maps exceptions to the uniform envelope without exposing internals. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final int MAX_SAFE_MESSAGE_LENGTH = 300;

    @ExceptionHandler(ForgeXException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleForgeXException(
            ForgeXException exception, HttpServletRequest request) {
        return error(exception.code(), exception.getMessage(), exception.details(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpServletRequest request) {
        List<FieldViolation> violations = new ArrayList<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            String field = fieldError.getField().isBlank() ? "request" : fieldError.getField();
            violations.add(new FieldViolation(field, safeMessage(fieldError.getDefaultMessage())));
        }
        violations.sort(Comparator.comparing(FieldViolation::field));
        return error(
                ApiErrorCode.VALIDATION_FAILED,
                ApiErrorCode.VALIDATION_FAILED.defaultMessage(),
                new ErrorDetails(violations),
                request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleConstraintViolation(
            ConstraintViolationException exception, HttpServletRequest request) {
        List<FieldViolation> violations = exception.getConstraintViolations().stream()
                .map(violation -> new FieldViolation(
                        Objects.toString(violation.getPropertyPath(), "request"), safeMessage(violation.getMessage())))
                .sorted(Comparator.comparing(FieldViolation::field))
                .toList();
        return error(
                ApiErrorCode.VALIDATION_FAILED,
                ApiErrorCode.VALIDATION_FAILED.defaultMessage(),
                new ErrorDetails(violations),
                request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleUnreadableBody(
            HttpMessageNotReadableException exception, HttpServletRequest request) {
        return error(ApiErrorCode.VALIDATION_FAILED, "The request body is missing or malformed.", null, request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleMissingParameter(
            MissingServletRequestParameterException exception, HttpServletRequest request) {
        return validationFailure(exception.getParameterName(), "is required", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
        return validationFailure(exception.getName(), "has an invalid value", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception, HttpServletRequest request) {
        return error(ApiErrorCode.METHOD_NOT_ALLOWED, ApiErrorCode.METHOD_NOT_ALLOWED.defaultMessage(), null, request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleMediaType(
            HttpMediaTypeNotSupportedException exception, HttpServletRequest request) {
        return error(
                ApiErrorCode.UNSUPPORTED_MEDIA_TYPE,
                ApiErrorCode.UNSUPPORTED_MEDIA_TYPE.defaultMessage(),
                null,
                request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleUploadTooLarge(
            MaxUploadSizeExceededException exception, HttpServletRequest request) {
        return error(ApiErrorCode.PAYLOAD_TOO_LARGE, ApiErrorCode.PAYLOAD_TOO_LARGE.defaultMessage(), null, request);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ApiEnvelope<Object>> handleNotFound(Exception exception, HttpServletRequest request) {
        return error(ApiErrorCode.NOT_FOUND, ApiErrorCode.NOT_FOUND.defaultMessage(), null, request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiEnvelope<Object>> handleResponseStatus(
            ResponseStatusException exception, HttpServletRequest request) {
        ApiErrorCode code = mapStatus(exception.getStatusCode().value());
        return error(code, code.defaultMessage(), null, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiEnvelope<Object>> handleUnexpected(Exception exception, HttpServletRequest request) {
        String traceId = TraceContext.from(request);
        log.error("Unhandled request failure traceId={}", traceId, exception);
        return error(ApiErrorCode.INTERNAL_ERROR, ApiErrorCode.INTERNAL_ERROR.defaultMessage(), null, request);
    }

    private static ResponseEntity<ApiEnvelope<Object>> validationFailure(
            String field, String reason, HttpServletRequest request) {
        FieldViolation violation = new FieldViolation(field == null || field.isBlank() ? "request" : field, reason);
        return error(
                ApiErrorCode.VALIDATION_FAILED,
                ApiErrorCode.VALIDATION_FAILED.defaultMessage(),
                new ErrorDetails(List.of(violation)),
                request);
    }

    private static ResponseEntity<ApiEnvelope<Object>> error(
            ApiErrorCode code, String message, Object details, HttpServletRequest request) {
        String safeMessage = message == null || message.isBlank() ? code.defaultMessage() : message;
        return ResponseEntity.status(code.httpStatus())
                .body(ApiEnvelope.error(code, safeMessage, details, TraceContext.from(request)));
    }

    private static String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "is invalid";
        }
        String cleaned = message.replaceAll("[\\p{Cntrl}]", " ").strip();
        return cleaned.length() <= MAX_SAFE_MESSAGE_LENGTH ? cleaned : cleaned.substring(0, MAX_SAFE_MESSAGE_LENGTH);
    }

    private static ApiErrorCode mapStatus(int status) {
        return switch (status) {
            case 400 -> ApiErrorCode.BAD_REQUEST;
            case 401 -> ApiErrorCode.UNAUTHORIZED;
            case 403 -> ApiErrorCode.FORBIDDEN;
            case 404 -> ApiErrorCode.NOT_FOUND;
            case 405 -> ApiErrorCode.METHOD_NOT_ALLOWED;
            case 409 -> ApiErrorCode.CONFLICT;
            case 413 -> ApiErrorCode.PAYLOAD_TOO_LARGE;
            case 415 -> ApiErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case 429 -> ApiErrorCode.RATE_LIMITED;
            default -> ApiErrorCode.INTERNAL_ERROR;
        };
    }
}

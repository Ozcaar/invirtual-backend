package com.ozcaar.invirtual.common.exception.global;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    // ---------- Security ----------
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiError> handleBadCredentials(BadCredentialsException ex) {
        return build(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Credenciales inválidas");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex) {
        return build(HttpStatus.FORBIDDEN, "FORBIDDEN",
                defaultIfBlank(ex.getMessage(), "No tienes permiso para realizar esta acción"));
    }

    // ---------- Custom domain exceptions ----------
    @ExceptionHandler(DraftPublicationException.class)
    public ResponseEntity<ApiError> handleDraftPublication(DraftPublicationException ex) {
        return build(ex.getStatus(), ex.getReason(), ex.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(NotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", defaultIfBlank(ex.getMessage(), "No encontrado."));
    }

    @ExceptionHandler({ ConflictException.class, AlreadyExistsException.class })
    public ResponseEntity<ApiError> handleConflict(RuntimeException ex) {
        return build(HttpStatus.CONFLICT, "CONFLICT", defaultIfBlank(ex.getMessage(), "Conflicto."));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiError> handleForbidden(ForbiddenException ex) {
        return build(HttpStatus.FORBIDDEN, "FORBIDDEN", defaultIfBlank(ex.getMessage(), "Prohibido."));
    }

    @ExceptionHandler(GlobalBadRequestException.class)
    public ResponseEntity<ApiError> handleBadRequest(GlobalBadRequestException ex) {
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", defaultIfBlank(ex.getMessage(), "Solicitud inválida."));
    }

    // ---------- Validation ----------
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiFieldsError> handleManve(MethodArgumentNotValidException ex) {
        var details = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldDetail)
                .toList();

        return buildFields(HttpStatus.BAD_REQUEST, "BAD_REQUEST", details);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiFieldsError> handleHmve(HandlerMethodValidationException ex) {
        var details = ex.getAllErrors().stream()
                .map(this::toFieldDetail)
                .toList();

        return buildFields(HttpStatus.BAD_REQUEST, "BAD_REQUEST", details);
    }

    private ApiFieldsError.FieldErrorDetail toFieldDetail(MessageSourceResolvable err) {
        if (err instanceof FieldError fe) {
            return new ApiFieldsError.FieldErrorDetail(
                    fe.getField(),
                    fe.getDefaultMessage(),
                    fe.getRejectedValue() == null ? null : String.valueOf(fe.getRejectedValue()),
                    "Error de validación en los datos enviados.");
        }

        if (err instanceof ObjectError oe) {
            return new ApiFieldsError.FieldErrorDetail(
                    oe.getObjectName(),
                    oe.getDefaultMessage(),
                    null,
                    "Error de validación en los datos enviados.");
        }

        // fallback por si llega otro tipo
        return new ApiFieldsError.FieldErrorDetail(
                "request",
                "Error de validación en los datos enviados.",
                null,
                "Error de validación en los datos enviados.");
    }

    // ---------- Bad JSON / request ----------

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {

        Throwable cause = ex.getCause();

        if (cause instanceof InvalidFormatException ife) {

            String field = ife.getPath() != null && !ife.getPath().isEmpty()
                    ? ife.getPath().get(ife.getPath().size() - 1).getFieldName()
                    : "body";

            Object rejectedValue = ife.getValue();
            Class<?> targetType = ife.getTargetType();

            // Invalid enum case
            if (targetType != null && targetType.isEnum()) {
                Object[] allowed = targetType.getEnumConstants();
                return build(
                        HttpStatus.BAD_REQUEST,
                        "BAD_REQUEST",
                        "Valor inválido para '%s': '%s'. Valores válidos: %s"
                                .formatted(field, rejectedValue, java.util.Arrays.toString(allowed)));
            }
        }

        // Fallback Malformed JSON
        log.warn("Malformed JSON request", ex);
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "JSON inválido o no se pudo leer.");
    }

    @ExceptionHandler(InvalidDataAccessApiUsageException.class)
    public ResponseEntity<ApiError> handleInvalidDataAccess(InvalidDataAccessApiUsageException ex) {
        log.warn("Invalid data access usage", ex);
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Solicitud inválida.");
    }

    // ---------- Method not supported ----------
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex) {

        String attempted = ex.getMethod();

        Set<HttpMethod> supportedMethods = ex.getSupportedHttpMethods();

        String allowHeader = (supportedMethods == null || supportedMethods.isEmpty())
                ? null
                : supportedMethods.stream()
                        .map(HttpMethod::name)
                        .sorted()
                        .collect(Collectors.joining(", "));

        String message = (allowHeader == null)
                ? "Método HTTP no permitido."
                : "Método HTTP no permitido. Usaste '%s'. Métodos permitidos: %s."
                        .formatted(
                                attempted == null ? "UNKNOWN" : attempted,
                                allowHeader);

        ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED);

        if (allowHeader != null) {
            builder.header(HttpHeaders.ALLOW, allowHeader);
        }

        return builder.body(new ApiError(
                HttpStatus.METHOD_NOT_ALLOWED.value(),
                "METHOD_NOT_ALLOWED",
                message));
    }

    // ---------- Missing header ----------
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiError> handleMissingRequestHeader(MissingRequestHeaderException ex) {

        String headerName = ex.getHeaderName();

        String message = "Falta el header requerido '%s'.".formatted(headerName);

        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message);
    }

    // =========================================================================================

    // ---------- Fallback ----------
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(Exception ex) {
        log.error("Unhandled exception", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "Error interno.");
    }

    // ---------- Helpers ----------
    @SuppressWarnings("null")
    private ResponseEntity<ApiError> build(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .body(new ApiError(status.value(), code, message));
    }

    @SuppressWarnings("null")
    private ResponseEntity<ApiFieldsError> buildFields(HttpStatus status, String code,
            List<ApiFieldsError.FieldErrorDetail> details) {
        return ResponseEntity.status(status)
                .body(new ApiFieldsError(status.value(), code, details));
    }

    private String defaultIfBlank(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }
}

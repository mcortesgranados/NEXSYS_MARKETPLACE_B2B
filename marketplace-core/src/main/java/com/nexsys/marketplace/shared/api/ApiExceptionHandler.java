package com.nexsys.marketplace.shared.api;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * Traduce toda excepcion a un problema RFC 9457 ({@code application/problem+json}) con el catalogo
 * unico {@link ErrorCode}, el {@code correlationId} de la solicitud y los campos de detalle
 * ({@code errors[]}, {@code retryAfter}, {@code tenantId} cuando existe contexto de tenant).
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String PROBLEM_TYPE_BASE = "https://api.nexsys.local/problems/";
    private static final String RETRY_AFTER_HEADER = "Retry-After";
    private static final String TENANT_MDC_KEY = "tenantId";

    /** Detalle de un campo invalido dentro de {@code errors[]}. */
    public record FieldViolation(String field, String message) {
    }

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ProblemDetail> handleDomain(DomainException exception, HttpServletRequest request) {
        return respond(exception.errorCode(), exception.getMessage(), request, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleBodyValidation(
            MethodArgumentNotValidException exception, HttpServletRequest request) {
        List<FieldViolation> violations = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(
                        error.getField(),
                        error.getDefaultMessage() == null ? "valor invalido" : error.getDefaultMessage()))
                .toList();
        return respond(ErrorCode.VALIDATION_FAILED, "La solicitud contiene campos invalidos", request, violations);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException exception, HttpServletRequest request) {
        List<FieldViolation> violations = exception.getConstraintViolations().stream()
                .map(violation -> new FieldViolation(
                        lastNode(violation.getPropertyPath().toString()),
                        violation.getMessage()))
                .toList();
        return respond(ErrorCode.VALIDATION_FAILED, "La solicitud contiene campos invalidos", request, violations);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadableBody(
            HttpMessageNotReadableException exception, HttpServletRequest request) {
        return respond(ErrorCode.VALIDATION_FAILED, "El cuerpo de la solicitud no es legible", request, null);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
        return respond(ErrorCode.VALIDATION_FAILED,
                "Valor invalido para el parametro '" + exception.getName() + "'", request, null);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ProblemDetail> handleMissingParameter(
            MissingServletRequestParameterException exception, HttpServletRequest request) {
        return respond(ErrorCode.VALIDATION_FAILED,
                "Falta el parametro obligatorio '" + exception.getParameterName() + "'", request, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(NoResourceFoundException exception, HttpServletRequest request) {
        return respond(ErrorCode.NOT_FOUND, "El recurso solicitado no existe", request, null);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoHandler(NoHandlerFoundException exception, HttpServletRequest request) {
        return respond(ErrorCode.NOT_FOUND, "El recurso solicitado no existe", request, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception, HttpServletRequest request) {
        return respond(ErrorCode.METHOD_NOT_ALLOWED,
                "El metodo " + exception.getMethod() + " no esta permitido en este recurso", request, null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException exception, HttpServletRequest request) {
        return respond(ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                "Tipo de contenido no soportado; se espera application/json", request, null);
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(
            org.springframework.security.access.AccessDeniedException exception, HttpServletRequest request) {
        return respond(ErrorCode.FORBIDDEN,
                "El rol o scope del token no permite esta accion", request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleIntegrityViolation(
            DataIntegrityViolationException exception, HttpServletRequest request) {
        log.warn("Restriccion de integridad violada: {}", exception.getMostSpecificCause().getMessage());
        return respond(ErrorCode.CONFLICT, "La operacion entra en conflicto con datos existentes", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception exception, HttpServletRequest request) {
        log.error("Error no controlado en {} {}", request.getMethod(), request.getRequestURI(), exception);
        return respond(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.title(), request, null);
    }

    private ResponseEntity<ProblemDetail> respond(
            ErrorCode errorCode, String detail, HttpServletRequest request, List<FieldViolation> violations) {
        String correlationId = CorrelationId.current();
        String safeDetail = detail == null || detail.isBlank() ? errorCode.title() : detail;

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatusCode.valueOf(errorCode.httpStatus()), safeDetail);
        problem.setTitle(errorCode.title());
        problem.setType(URI.create(PROBLEM_TYPE_BASE + errorCode.code().toLowerCase(Locale.ROOT)));
        if (request.getRequestURI() != null) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
        problem.setProperty("code", errorCode.code());
        problem.setProperty("correlationId", correlationId);

        String tenantId = MDC.get(TENANT_MDC_KEY);
        if (tenantId != null && !tenantId.isBlank()) {
            problem.setProperty("tenantId", tenantId);
        }
        if (violations != null) {
            problem.setProperty("errors", violations);
        }

        Integer retryAfter = errorCode.retryAfterSeconds();
        if (retryAfter != null) {
            problem.setProperty("retryAfter", retryAfter);
        }

        ResponseEntity.BodyBuilder builder = ResponseEntity.status(errorCode.httpStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header(CorrelationId.HEADER, correlationId);
        if (retryAfter != null) {
            builder.header(RETRY_AFTER_HEADER, retryAfter.toString());
        }
        return builder.body(problem);
    }

    private static String lastNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        return dot >= 0 ? propertyPath.substring(dot + 1) : propertyPath;
    }
}

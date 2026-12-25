package com.nexsys.marketplace.shared.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.api.CorrelationId;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Escribe los rechazos de seguridad (401/403) con el mismo contrato RFC 9457 del resto de la API
 * (WF-02): {@code application/problem+json} con {@code code} del catalogo y {@code correlationId}.
 * Se usa desde el punto de entrada y el manejador de acceso denegado de Spring Security, que corren
 * fuera del {@code @RestControllerAdvice}.
 */
@Component
public class SecurityProblemWriter {

    private static final String PROBLEM_TYPE_BASE = "https://api.nexsys.local/problems/";

    private final ObjectMapper objectMapper;

    public SecurityProblemWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode errorCode, String detail)
            throws IOException {
        String correlationId = CorrelationId.current();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", PROBLEM_TYPE_BASE + errorCode.code().toLowerCase(Locale.ROOT));
        body.put("title", errorCode.title());
        body.put("status", errorCode.httpStatus());
        body.put("detail", detail == null || detail.isBlank() ? errorCode.title() : detail);
        body.put("instance", request.getRequestURI());
        body.put("code", errorCode.code());
        body.put("correlationId", correlationId);

        response.setStatus(errorCode.httpStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader(CorrelationId.HEADER, correlationId);
        response.getOutputStream().write(objectMapper.writeValueAsBytes(body));
        response.flushBuffer();
    }
}

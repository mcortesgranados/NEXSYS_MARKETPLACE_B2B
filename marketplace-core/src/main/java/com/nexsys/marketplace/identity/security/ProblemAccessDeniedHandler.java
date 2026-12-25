package com.nexsys.marketplace.identity.security;

import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.security.SecurityProblemWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Manejador 403 de la cadena de seguridad (WF-12): un token autenticado sin el rol requerido por la
 * capa de seguridad. Las denegaciones de {@code @PreAuthorize} dentro del controlador las traduce el
 * {@code ApiExceptionHandler} al mismo contrato.
 */
@Component
public class ProblemAccessDeniedHandler implements AccessDeniedHandler {

    private final SecurityProblemWriter problemWriter;

    public ProblemAccessDeniedHandler(SecurityProblemWriter problemWriter) {
        this.problemWriter = problemWriter;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        problemWriter.write(request, response, ErrorCode.FORBIDDEN,
                "El rol o scope del token no permite esta accion");
    }
}

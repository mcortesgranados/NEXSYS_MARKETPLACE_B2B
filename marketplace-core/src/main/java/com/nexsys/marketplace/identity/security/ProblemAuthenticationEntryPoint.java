package com.nexsys.marketplace.identity.security;

import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.security.SecurityProblemWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** Punto de entrada 401 (WF-12): sin token, token invalido, sin {@code tid} o sin {@code tv}. */
@Component
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SecurityProblemWriter problemWriter;

    public ProblemAuthenticationEntryPoint(SecurityProblemWriter problemWriter) {
        this.problemWriter = problemWriter;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        problemWriter.write(request, response, ErrorCode.UNAUTHENTICATED,
                "Token ausente, invalido, vencido o revocado");
    }
}

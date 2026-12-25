package com.nexsys.marketplace.support;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Solo para pruebas HTTP: abre el ambito de tenant a partir de la cabecera {@value #HEADER}, en lugar
 * del filtro JWT que llega con WF-12. El tenant sigue siendo el unico autorizado del contexto; la
 * cabecera es el sustituto de prueba del claim {@code tid}.
 */
public class TestTenantFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Test-Tenant";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String raw = request.getHeader(HEADER);
        if (raw == null || raw.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        UUID tenantId;
        try {
            tenantId = UUID.fromString(raw.trim());
        } catch (IllegalArgumentException invalid) {
            chain.doFilter(request, response);
            return;
        }
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
            chain.doFilter(request, response);
        }
    }
}

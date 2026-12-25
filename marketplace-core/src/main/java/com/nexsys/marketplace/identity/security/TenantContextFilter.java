package com.nexsys.marketplace.identity.security;

import com.nexsys.marketplace.identity.app.TokenVerifier;
import com.nexsys.marketplace.identity.domain.InvalidTokenException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.security.MarketplaceAuthenticationToken;
import com.nexsys.marketplace.shared.security.SecurityProblemWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Abre el ambito de tenant a partir del claim {@code tid} y verifica la sesion contra
 * {@code user_account} (WF-12). Corre dentro de la cadena de Spring Security, despues de autorizar:
 * todo lo que queda por debajo (controladores y filtros de orden 0 como el de idempotencia) ve el
 * {@code TenantContextHolder} fijado y el {@code MDC.tenantId} publicado.
 *
 * <p>Si la cuenta no existe en el tenant, no esta {@code ACTIVE} o el {@code token_version} no
 * coincide, la peticion termina en {@code 401 UNAUTHENTICATED} con el contrato RFC 9457.</p>
 */
public class TenantContextFilter extends OncePerRequestFilter {

    private static final String TENANT_MDC_KEY = "tenantId";

    private final TokenVerifier tokenVerifier;
    private final SecurityProblemWriter problemWriter;

    public TenantContextFilter(TokenVerifier tokenVerifier, SecurityProblemWriter problemWriter) {
        this.tokenVerifier = tokenVerifier;
        this.problemWriter = problemWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof MarketplaceAuthenticationToken token)) {
            chain.doFilter(request, response);
            return;
        }
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(token.tenantId())) {
            String previousTenant = MDC.get(TENANT_MDC_KEY);
            MDC.put(TENANT_MDC_KEY, token.tenantId().toString());
            try {
                TokenVerifier.VerifiedUser verified = tokenVerifier.verify(
                        token.tenantId(), token.subject(), token.tokenVersion());
                SecurityContextHolder.getContext().setAuthentication(token.verifiedAs(verified.userId()));
                chain.doFilter(request, response);
            } catch (InvalidTokenException invalid) {
                SecurityContextHolder.clearContext();
                problemWriter.write(request, response, ErrorCode.UNAUTHENTICATED, invalid.getMessage());
            } finally {
                if (previousTenant == null) {
                    MDC.remove(TENANT_MDC_KEY);
                } else {
                    MDC.put(TENANT_MDC_KEY, previousTenant);
                }
            }
        }
    }
}

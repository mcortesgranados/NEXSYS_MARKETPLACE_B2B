package com.nexsys.marketplace.shared.api;

import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.security.MarketplaceAuthenticationToken;
import com.nexsys.marketplace.shared.security.SecurityProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Limite de tasa por token/tenant y endpoint (WF-13, 05 §7.2). Clave del cubo:
 * {@code tenant|sujeto|METODO ruta}. Corre despues de la cadena de Spring Security (orden -100, que ya
 * autentico el JWT y abrio el tenant) y de {@code CorrelationIdFilter}, y antes de la idempotencia
 * (orden 0: un 429 no gasta clave de idempotencia ni abre transaccion).
 *
 * <p>Sin sujeto autenticado (rutas publicas, emisor local) el filtro no interviene: el limite de esos
 * caminos es responsabilidad del gateway. Al exceder responde {@code 429 TOO_MANY_REQUESTS} con el
 * mismo contrato RFC 9457 y {@code Retry-After} en segundos.</p>
 */
@Component
@Order(-50)
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitProperties properties;
    private final TokenBucketRateLimiter limiter;
    private final SecurityProblemWriter problemWriter;

    public RateLimitFilter(RateLimitProperties properties, SecurityProblemWriter problemWriter) {
        this.properties = properties;
        this.problemWriter = problemWriter;
        this.limiter = new TokenBucketRateLimiter(properties.getCapacity(), properties.getRefillPerSecond(),
                properties.getMaxBuckets());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!properties.isEnabled() || !(authentication instanceof MarketplaceAuthenticationToken token)) {
            chain.doFilter(request, response);
            return;
        }
        String key = token.tenantId() + "|" + token.subject() + "|" + request.getMethod() + " "
                + request.getRequestURI();
        long retryAfterSeconds = limiter.tryAcquire(key);
        if (retryAfterSeconds > 0L) {
            int retryAfter = (int) Math.min(Integer.MAX_VALUE, retryAfterSeconds);
            problemWriter.write(request, response, ErrorCode.TOO_MANY_REQUESTS,
                    "Se supero el limite de tasa para este recurso; reintente en " + retryAfter + " s", retryAfter);
            return;
        }
        chain.doFilter(request, response);
    }
}

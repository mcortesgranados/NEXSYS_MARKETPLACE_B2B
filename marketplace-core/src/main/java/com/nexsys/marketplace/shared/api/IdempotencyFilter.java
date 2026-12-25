package com.nexsys.marketplace.shared.api;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Filtro de idempotencia HTTP (WF-29). Solo actua sobre comandos marcados {@link Idempotent}; el resto
 * de solicitudes pasa intacto.
 *
 * <p>Flujo: lee la clave y el cuerpo (sin consumirlo), y delega en {@link IdempotencyService}, que abre
 * la transaccion, inserta el registro {@code IN_PROGRESS}, ejecuta la cadena (controlador + manejo de
 * errores) sobre una respuesta capturada y guarda la respuesta al confirmar. Si toca reproducir, escribe
 * la respuesta guardada con {@code Idempotency-Replayed: true}; los rechazos de idempotencia se
 * traducen con el mismo {@code @RestControllerAdvice} que el resto de la API (mismo contrato RFC 9457).</p>
 *
 * <p>Orden: {@code 0}, despues de la cadena de Spring Security (orden -100), que autentica el JWT y
 * abre el contexto de tenant ({@code TenantContextFilter}, WF-12), y despues de
 * {@code CorrelationIdFilter} (HIGHEST_PRECEDENCE). Necesita ambos antes de abrir la transaccion.</p>
 */
@Component
@Order(0)
public class IdempotencyFilter extends OncePerRequestFilter {

    private final IdempotencyService idempotencyService;
    private final RequestMappingHandlerMapping handlerMapping;
    private final HandlerExceptionResolver exceptionResolver;

    public IdempotencyFilter(IdempotencyService idempotencyService,
                             RequestMappingHandlerMapping handlerMapping,
                             @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        this.idempotencyService = idempotencyService;
        this.handlerMapping = handlerMapping;
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!isIdempotentCommand(request)) {
            chain.doFilter(request, response);
            return;
        }

        CachedBodyRequestWrapper cachedRequest = new CachedBodyRequestWrapper(request);
        ContentCachingResponseWrapper bufferedResponse = new ContentCachingResponseWrapper(response);
        try {
            IdempotencyService.PreparedCommand command = idempotencyService.prepare(
                    cachedRequest.getMethod(),
                    cachedRequest.getRequestURI(),
                    cachedRequest.getHeader(IdempotencyService.HEADER),
                    cachedRequest.getBody());
            IdempotencyService.Outcome outcome = idempotencyService.execute(
                    command, new Capture(bufferedResponse), () -> chain.doFilter(cachedRequest, bufferedResponse));
            if (outcome.replayed()) {
                writeReplay(response, outcome);
            } else {
                bufferedResponse.copyBodyToResponse();
            }
        } catch (DomainException rejection) {
            exceptionResolver.resolveException(request, response, null, rejection);
        }
    }

    private boolean isIdempotentCommand(HttpServletRequest request) {
        try {
            HandlerExecutionChain handlerChain = handlerMapping.getHandler(request);
            if (handlerChain == null) {
                return false;
            }
            Object handler = handlerChain.getHandler();
            return handler instanceof HandlerMethod handlerMethod && handlerMethod.hasMethodAnnotation(Idempotent.class);
        } catch (Exception notMapped) {
            return false;
        }
    }

    private static void writeReplay(HttpServletResponse response, IdempotencyService.Outcome outcome) {
        response.reset();
        response.setStatus(outcome.status());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        // reset() borra las cabeceras de la solicitud; la correlacion de esta solicitud se vuelve a publicar.
        response.setHeader(CorrelationId.HEADER, CorrelationId.current());
        response.setHeader(IdempotencyService.REPLAYED_HEADER, "true");
        byte[] body = outcome.body() == null ? new byte[0] : outcome.body().getBytes(StandardCharsets.UTF_8);
        response.setContentLength(body.length);
        try {
            response.getOutputStream().write(body);
            response.flushBuffer();
        } catch (IOException failure) {
            throw new IllegalStateException("No se pudo escribir la respuesta reproducida", failure);
        }
    }

    private record Capture(ContentCachingResponseWrapper response) implements IdempotencyService.ResponseCapture {

        @Override
        public int status() {
            return response.getStatus();
        }

        @Override
        public String body() {
            return new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
        }
    }
}

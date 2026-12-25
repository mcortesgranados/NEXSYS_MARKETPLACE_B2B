package com.nexsys.marketplace.identity.security;

import com.nexsys.marketplace.identity.app.AuthorizationService;
import com.nexsys.marketplace.shared.security.PolicyAttributes;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Aspecto de autorizacion ABAC (WF-13): intercepta los metodos publicos anotados con
 * {@link RequiresPolicy} y delega en {@link AuthorizationService}. No toca metodos privados (Spring AOP
 * solo teje llamadas a traves del proxy) ni el paquete {@code domain}.
 *
 * <p>Orden {@code 200}: {@code @PreAuthorize} (RBAC por rol o scope, orden 100) corre antes, de modo que
 * un token sin el rol exigido recibe {@code 403 FORBIDDEN} y solo cuando el rol pasa se evalua la
 * politica ({@code 403 NOT_AUTHORIZED}). Atributos del recurso: si un argumento implementa
 * {@link PolicyAttributes}, sus claves se exponen como {@code resource.<clave>}; el primer argumento
 * {@code UUID} se toma como id del recurso para la auditoria.</p>
 */
@Aspect
@Component
@Order(200)
public class AuthorizationAspect {

    private final AuthorizationService authorizationService;

    public AuthorizationAspect(AuthorizationService authorizationService) {
        this.authorizationService = authorizationService;
    }

    @Before("@annotation(requiresPolicy)")
    public void authorize(JoinPoint joinPoint, RequiresPolicy requiresPolicy) {
        Map<String, Object> attributes = Map.of();
        UUID resourceId = null;
        for (Object argument : joinPoint.getArgs()) {
            if (argument instanceof PolicyAttributes declared && declared.policyAttributes() != null) {
                attributes = declared.policyAttributes();
            }
            if (resourceId == null && argument instanceof UUID id) {
                resourceId = id;
            }
        }
        authorizationService.authorizeOrThrow(requiresPolicy.resource(), requiresPolicy.action(), attributes, resourceId);
    }
}

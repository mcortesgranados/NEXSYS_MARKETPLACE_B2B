package com.nexsys.marketplace.audit.security;

import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.audit.AuditPayload;
import com.nexsys.marketplace.shared.audit.AuditRecord;
import com.nexsys.marketplace.shared.audit.AuditRecorder;
import com.nexsys.marketplace.shared.audit.Audited;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.lang.reflect.RecordComponent;
import java.util.Map;
import java.util.UUID;

/**
 * Aspecto de auditoria (WF-14): al terminar con exito un metodo anotado con {@link Audited} escribe un
 * {@code audit_event} encadenado con el actor del token ({@code ActorId.current()}), el {@code resourceId}
 * (primer argumento {@code UUID} o componente {@code id} del retorno) y los datos de entrada/salida si
 * implementan {@link AuditPayload}.
 *
 * <p>Orden {@code 300}: corre despues de {@code @PreAuthorize} (100) y de {@code @RequiresPolicy} (200),
 * y solo si el metodo devolvio sin excepcion: un rechazo no deja un evento de exito.</p>
 */
@Aspect
@Component
@Order(300)
public class AuditAspect {

    private final AuditRecorder auditRecorder;

    public AuditAspect(AuditRecorder auditRecorder) {
        this.auditRecorder = auditRecorder;
    }

    @AfterReturning(pointcut = "@annotation(audited)", returning = "result")
    public void audit(JoinPoint joinPoint, Audited audited, Object result) {
        Map<String, Object> before = null;
        Map<String, Object> after = null;
        if (result instanceof AuditPayload payload) {
            after = payload.auditPayload();
        }
        // El recurso auditado es el id del retorno (componente "id"); si el metodo no devuelve uno,
        // el primer argumento UUID. Asi no se confunde con el argumento actorId de los comandos.
        UUID resourceId = idFromResult(result);
        for (Object argument : joinPoint.getArgs()) {
            if (before == null && argument instanceof AuditPayload payload) {
                before = payload.auditPayload();
            }
            if (resourceId == null && argument instanceof UUID id) {
                resourceId = id;
            }
        }
        auditRecorder.record(new AuditRecord(audited.action(), audited.resourceType(), resourceId,
                ActorId.current(), before, after));
    }

    private static UUID idFromResult(Object result) {
        if (result == null || !result.getClass().isRecord()) {
            return null;
        }
        for (RecordComponent component : result.getClass().getRecordComponents()) {
            if ("id".equals(component.getName())) {
                try {
                    Object value = component.getAccessor().invoke(result);
                    return value instanceof UUID id ? id : null;
                } catch (ReflectiveOperationException inaccessible) {
                    return null;
                }
            }
        }
        return null;
    }
}

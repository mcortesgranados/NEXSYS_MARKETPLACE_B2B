package com.nexsys.marketplace.shared.audit;

import java.util.Map;
import java.util.UUID;

/**
 * Datos minimos de un evento de auditoria (WF-13/WF-14). El tenant y el {@code correlationId} salen del
 * contexto de la peticion ({@code TenantContextHolder} y MDC), nunca del cuerpo.
 *
 * @param action       accion auditable ({@code AuthorizationDenied}, {@code UserInvited},
 *                     {@code AccessPolicyDefined}...)
 * @param resourceType tipo de recurso ({@code UserAccount}, {@code SalesOrder}, {@code AccessPolicy}...)
 * @param resourceId   id del recurso si se conoce
 * @param actorId      {@code user_account.id} del actor verificado
 * @param before       datos de entrada de la operacion (se guardan en {@code before_json} y su SHA-256
 *                     en {@code before_hash}); puede ser {@code null}
 * @param after        resultado de la operacion (se guardan en {@code after_json} y su SHA-256 en
 *                     {@code after_hash}); puede ser {@code null}
 */
public record AuditRecord(String action, String resourceType, UUID resourceId, UUID actorId,
                          Map<String, Object> before, Map<String, Object> after) {

    /** Atajo para eventos sin datos de entrada (autorizacion, cambios de configuracion...). */
    public AuditRecord(String action, String resourceType, UUID resourceId, UUID actorId,
                       Map<String, Object> after) {
        this(action, resourceType, resourceId, actorId, null, after);
    }
}

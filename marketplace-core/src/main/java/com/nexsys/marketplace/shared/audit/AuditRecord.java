package com.nexsys.marketplace.shared.audit;

import java.util.Map;
import java.util.UUID;

/**
 * Datos minimos de un evento de auditoria (WF-13). El tenant y el {@code correlationId} salen del
 * contexto de la peticion ({@code TenantContextHolder} y MDC), nunca del cuerpo.
 *
 * @param action       accion auditable ({@code AuthorizationDenied}, {@code CrossTenantAccess},
 *                     {@code AccessPolicyDefined}...)
 * @param resourceType tipo de recurso ({@code AccessPolicy}, {@code Discount}, {@code UserAccount}...)
 * @param resourceId   id del recurso si se conoce
 * @param actorId      {@code user_account.id} del actor verificado
 * @param after        detalle en JSON del intento (roles, motivo, politica, accion pedida)
 */
public record AuditRecord(String action, String resourceType, UUID resourceId, UUID actorId,
                          Map<String, Object> after) {
}

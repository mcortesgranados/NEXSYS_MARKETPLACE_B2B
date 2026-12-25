package com.nexsys.marketplace.identity.domain;

import java.util.Map;
import java.util.UUID;

/**
 * Atributos del sujeto para {@link PolicyCondition} (WF-13): {@code partnerId}, {@code territory},
 * {@code segment}... que el evaluador expone como {@code actor.<clave>}.
 *
 * <p>En WF-13 la cuenta de usuario ({@code user_account}) aun no esta vinculada a un partner, asi que la
 * implementacion por defecto devuelve un mapa vacio y solo existen {@code actor.id}, {@code actor.subject}
 * y {@code actor.tenantId}. WF-07 (partner y clientes finales) implementa el resolver contra la base y
 * entonces {@code actor.partnerId == resource.partnerId} se evalua con datos reales.</p>
 */
public interface ActorAttributesResolver {

    Map<String, Object> resolve(UUID tenantId, UUID userId, String subject);
}

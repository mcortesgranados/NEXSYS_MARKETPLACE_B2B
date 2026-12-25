package com.nexsys.marketplace.shared.security;

import java.util.Map;

/**
 * Argumento de un metodo anotado con {@link RequiresPolicy} que declara los atributos del recurso para
 * las condiciones de la politica (WF-13): {@code partnerId}, {@code territory}, {@code tenantId},
 * {@code ownerId}... El aspecto los expone como {@code resource.<clave>} al evaluador. Si ningun
 * argumento implementa esta interfaz, el recurso se evalua sin atributos (las condiciones que los
 * necesiten no aplican).
 */
public interface PolicyAttributes {

    Map<String, Object> policyAttributes();
}

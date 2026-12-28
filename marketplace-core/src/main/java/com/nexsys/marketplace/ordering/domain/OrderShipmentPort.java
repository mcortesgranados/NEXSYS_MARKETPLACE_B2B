package com.nexsys.marketplace.ordering.domain;

import java.util.UUID;

/**
 * Puerto de consulta de logistica para Ordering (WF-39): saber si la orden ya tiene un envio
 * despachado. Lo implementa {@code ordering.api.LogisticsShipmentAdapter} sobre la fachada
 * {@code logistics.api.ShipmentQueryFacade}; el dominio no conoce el contexto de logistica.
 */
public interface OrderShipmentPort {

    /** True si la orden tiene al menos un envio con despacho (shippedAt registrado). */
    boolean hasDispatchedShipment(UUID orderId);
}

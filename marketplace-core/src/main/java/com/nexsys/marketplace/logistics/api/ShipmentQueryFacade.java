package com.nexsys.marketplace.logistics.api;

import com.nexsys.marketplace.logistics.domain.ShipmentRepository;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Fachada publica de consulta de logistica para Ordering (WF-39): la usa el adaptador
 * {@code ordering.api.LogisticsShipmentAdapter} para rechazar la cancelacion de una orden que ya
 * tiene un envio despachado ({@code 409 ORDER_ALREADY_SHIPPED}).
 */
@Service
public class ShipmentQueryFacade {

    private final ShipmentRepository shipments;

    public ShipmentQueryFacade(ShipmentRepository shipments) {
        this.shipments = shipments;
    }

    public boolean hasDispatchedShipment(UUID orderId) {
        return shipments.existsDispatchedByOrderId(orderId);
    }
}

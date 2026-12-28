package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.logistics.api.ShipmentQueryFacade;
import com.nexsys.marketplace.ordering.domain.OrderShipmentPort;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Adaptador de {@link OrderShipmentPort} (WF-39): consulta la fachada publica de logistica para saber
 * si la orden ya tiene un envio despachado. Ordening no conoce {@code logistics.domain}.
 */
@Component
public class LogisticsShipmentAdapter implements OrderShipmentPort {

    private final ShipmentQueryFacade shipments;

    public LogisticsShipmentAdapter(ShipmentQueryFacade shipments) {
        this.shipments = shipments;
    }

    @Override
    public boolean hasDispatchedShipment(UUID orderId) {
        return shipments.hasDispatchedShipment(orderId);
    }
}

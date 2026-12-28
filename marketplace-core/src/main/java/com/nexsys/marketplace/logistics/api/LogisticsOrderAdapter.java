package com.nexsys.marketplace.logistics.api;

import com.nexsys.marketplace.logistics.domain.OrderFulfillmentPort;
import com.nexsys.marketplace.ordering.api.OrderFulfillmentFacade;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Adaptador de {@link OrderFulfillmentPort} sobre la fachada publica de Ordering (PKG-02). */
@Component
public class LogisticsOrderAdapter implements OrderFulfillmentPort {

    private final OrderFulfillmentFacade orders;

    public LogisticsOrderAdapter(OrderFulfillmentFacade orders) {
        this.orders = orders;
    }

    @Override
    public Optional<OrderSnapshot> findOrder(UUID orderId) {
        return orders.findOrder(orderId).map(this::snapshot);
    }

    @Override
    public Optional<OrderSnapshot> findOrderByLineId(UUID orderLineId) {
        return orders.findOrderByLineId(orderLineId).map(this::snapshot);
    }

    @Override
    public void markReturned(UUID orderId, UUID actorId, String reason) {
        orders.markReturned(orderId, actorId, reason);
    }

    private OrderSnapshot snapshot(OrderFulfillmentFacade.OrderSnapshot order) {
        return new OrderSnapshot(order.id(), order.status(), order.lines().stream()
                .map(line -> new LineSnapshot(line.id(), line.skuId(), line.quantity(), line.deliveredQuantity(),
                        line.reservationId(), line.status()))
                .toList());
    }
}

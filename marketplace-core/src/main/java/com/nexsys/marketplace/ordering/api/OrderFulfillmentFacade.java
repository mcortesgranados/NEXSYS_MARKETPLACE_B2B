package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.OrderService;
import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Fachada publica de orden para logistica (WF-38/WF-39): lectura de la orden con lo entregado por
 * linea (para validar envios y RMA) y la transicion a {@code RETURNED} cuando el RMA devuelve todo.
 * Evita exponer {@code ordering.domain} fuera del contexto (PKG-02).
 */
@Service
public class OrderFulfillmentFacade {

    private final SalesOrderRepository orders;
    private final OrderService orderService;

    public OrderFulfillmentFacade(SalesOrderRepository orders, OrderService orderService) {
        this.orders = orders;
        this.orderService = orderService;
    }

    public Optional<OrderSnapshot> findOrder(UUID orderId) {
        return orders.findById(orderId).map(this::snapshot);
    }

    public Optional<OrderSnapshot> findOrderByLineId(UUID orderLineId) {
        return orders.findByLineId(orderLineId).map(this::snapshot);
    }

    /** Pasa la orden a {@code RETURNED}; idempotente si ya lo estaba. */
    public void markReturned(UUID orderId, UUID actorId, String reason) {
        orderService.markReturned(orderId, actorId, reason);
    }

    private OrderSnapshot snapshot(SalesOrder order) {
        List<LineSnapshot> lines = order.getLines().stream()
                .map(line -> new LineSnapshot(line.getId(), line.getSkuId(), line.getQuantity(),
                        line.getDeliveredQuantity(), line.getReservationId(), line.getStatus().name()))
                .toList();
        return new OrderSnapshot(order.getId(), order.getTenantId(), order.getStatus().name(), lines);
    }

    public record OrderSnapshot(UUID id, UUID tenantId, String status, List<LineSnapshot> lines) {
    }

    public record LineSnapshot(UUID id, UUID skuId, int quantity, int deliveredQuantity, UUID reservationId,
                               String status) {
    }
}

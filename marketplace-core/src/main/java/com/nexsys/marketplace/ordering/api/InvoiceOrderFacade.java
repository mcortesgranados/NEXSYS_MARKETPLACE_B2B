package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderLine;
import com.nexsys.marketplace.ordering.domain.SalesOrderRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Fachada publica de orden para billing (E9); evita exponer ordering.domain fuera del contexto. */
@Service
public class InvoiceOrderFacade {

    private final SalesOrderRepository orders;

    public InvoiceOrderFacade(SalesOrderRepository orders) {
        this.orders = orders;
    }

    public Optional<OrderView> findOrder(UUID orderId) {
        return orders.findById(orderId).map(this::view);
    }

    private OrderView view(SalesOrder order) {
        List<OrderLineView> lines = order.getLines().stream()
                .map(line -> new OrderLineView(line.getId(), line.getSkuId(), line.getQuantity(),
                        line.getGrossAmount(), line.getDiscountAmount()))
                .toList();
        return new OrderView(order.getId(), order.getTenantId(), order.getPartnerId(), order.getEndCustomerId(),
                order.getCurrency(), order.getTotal(), order.getStatus().name(), lines);
    }

    public record OrderView(UUID id, UUID tenantId, UUID partnerId, UUID endCustomerId, String currency,
                            BigDecimal total, String status, List<OrderLineView> lines) {
    }

    public record OrderLineView(UUID id, UUID skuId, int quantity, BigDecimal grossAmount,
                                BigDecimal discountAmount) {
    }
}

package com.nexsys.marketplace.billing.api;

import com.nexsys.marketplace.billing.domain.InvoiceOrderPort;
import com.nexsys.marketplace.ordering.api.InvoiceOrderFacade;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
public class OrderingInvoiceOrderAdapter implements InvoiceOrderPort {

    private final InvoiceOrderFacade orders;

    public OrderingInvoiceOrderAdapter(InvoiceOrderFacade orders) {
        this.orders = orders;
    }

    @Override
    public Optional<OrderView> findOrder(UUID orderId) {
        return orders.findOrder(orderId).map(order -> new OrderView(
                order.id(),
                order.tenantId(),
                order.partnerId(),
                order.endCustomerId(),
                order.currency(),
                order.total(),
                order.status(),
                order.lines().stream().map(line -> new OrderLineView(
                        line.id(), line.skuId(), line.quantity(), line.grossAmount(), line.discountAmount()
                )).toList()
        ));
    }
}

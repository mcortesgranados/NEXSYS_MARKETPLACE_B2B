package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.PurchaseOrder;
import com.nexsys.marketplace.ordering.domain.PurchaseOrderLine;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Lectura de una orden de compra (WF-28) con sus lineas. */
public record PurchaseOrderResponse(
        UUID id,
        String poNumber,
        String type,
        UUID partnerId,
        UUID supplierId,
        UUID orderId,
        String externalRef,
        String status,
        String currency,
        BigDecimal total,
        Instant createdAt,
        List<Line> lines
) {

    public record Line(UUID id, UUID orderLineId, UUID skuId, int quantity, BigDecimal unitCost, BigDecimal total) {

        public static Line from(PurchaseOrderLine line) {
            return new Line(line.getId(), line.getOrderLineId(), line.getSkuId(), line.getQuantity(),
                    line.getUnitCost(), line.getTotal());
        }
    }

    public static PurchaseOrderResponse from(PurchaseOrder order) {
        return new PurchaseOrderResponse(order.getId(), order.getPoNumber(), order.getType().name(),
                order.getPartnerId(), order.getSupplierId(), order.getOrderId(), order.getExternalRef(),
                order.getStatus().name(), order.getCurrency(), order.getTotal(), order.getCreatedAt(),
                order.getLines().stream().map(Line::from).toList());
    }
}

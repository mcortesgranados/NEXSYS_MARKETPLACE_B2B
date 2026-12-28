package com.nexsys.marketplace.billing.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de lectura de orden para facturacion; el adaptador vive en {@code billing.api}. */
public interface InvoiceOrderPort {

    Optional<OrderView> findOrder(UUID orderId);

    record OrderView(
            UUID id,
            UUID tenantId,
            UUID partnerId,
            UUID endCustomerId,
            String currency,
            BigDecimal total,
            String status,
            List<OrderLineView> lines
    ) {
    }

    record OrderLineView(
            UUID id,
            UUID skuId,
            int quantity,
            BigDecimal grossAmount,
            BigDecimal discountAmount
    ) {
    }
}

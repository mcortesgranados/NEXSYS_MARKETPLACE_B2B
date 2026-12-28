package com.nexsys.marketplace.billing.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Puerto de cupo de credito para facturacion; el adaptador vive en {@code billing.api}. */
public interface InvoiceCreditPort {

    void settleInvoice(UUID tenantId, UUID partnerId, BigDecimal reservedForOrder, BigDecimal invoiceTotal,
                       String currency);

    void applyPayment(UUID tenantId, UUID partnerId, BigDecimal amount, String currency);
}

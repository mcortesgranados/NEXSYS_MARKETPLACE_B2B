package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.InvoiceSourceType;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Datos para emitir la factura de un origen de suscripcion (WF-34/WF-36): {@code sourceType} es
 * SUBSCRIPTION (activacion), SEAT_CHANGE (delta positivo prorrateado) o RENEWAL (termino completo).
 */
public record SubscriptionInvoiceRequest(
        InvoiceSourceType sourceType,
        UUID sourceId,
        UUID subscriptionId,
        UUID seatChangeId,
        UUID renewalId,
        UUID partnerId,
        UUID endCustomerId,
        UUID skuId,
        String description,
        int quantity,
        BigDecimal netAmount,
        String currency
) {
}

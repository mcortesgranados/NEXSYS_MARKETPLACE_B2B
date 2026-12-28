package com.nexsys.marketplace.billing.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.billing.domain.InvoiceSourceType;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Efectos de facturacion de los eventos de suscripcion (E10):
 * <ul>
 *   <li>{@code SubscriptionActivated} -> factura inicial con {@code sourceType = SUBSCRIPTION} y origen
 *       la suscripcion (unica por origen);</li>
 *   <li>{@code SeatChanged} -> si el delta es positivo, factura {@code SEAT_CHANGE} por el prorrateo;
 *       si es negativo, nota credito por el prorrateo (mismo {@code seatChangeId});</li>
 *   <li>{@code SubscriptionCancelled} -> nota credito por el importe no consumido;</li>
 *   <li>{@code RenewalCompleted} -> factura {@code RENEWAL} por el termino completo, sin prorrateo.</li>
 * </ul>
 * Cada efecto es idempotente a dos niveles: el inbox descarta la reentrega del mismo evento y la
 * factura activa por origen (mas el indice unico parcial) impide emitir dos veces el mismo documento.
 */
@Service
public class SubscriptionBillingService {

    private final InvoiceService invoiceService;
    private final ObjectMapper objectMapper;

    public SubscriptionBillingService(InvoiceService invoiceService, ObjectMapper objectMapper) {
        this.invoiceService = invoiceService;
        this.objectMapper = objectMapper;
    }

    public void onSubscriptionActivated(EventEnvelope event) {
        JsonNode payload = read(event);
        UUID subscriptionId = uuid(payload, "subscriptionId");
        if (invoiceService.hasActiveInvoice(InvoiceSourceType.SUBSCRIPTION, subscriptionId)) {
            return;
        }
        invoiceService.issueFromSubscription(new SubscriptionInvoiceRequest(
                InvoiceSourceType.SUBSCRIPTION, subscriptionId, subscriptionId, null, null,
                uuid(payload, "partnerId"), optUuid(payload, "endCustomerId"), uuid(payload, "skuId"),
                "Suscripcion " + payload.path("termMonths").asInt() + " meses x " + payload.path("quantity").asInt() + " asientos",
                payload.path("quantity").asInt(), decimal(payload, "termAmount"), text(payload, "currency")));
    }

    public void onSeatChanged(EventEnvelope event) {
        JsonNode payload = read(event);
        UUID subscriptionId = uuid(payload, "subscriptionId");
        UUID seatChangeId = uuid(payload, "seatChangeId");
        int delta = payload.path("delta").asInt();
        BigDecimal proration = decimal(payload, "prorationAmount");
        if (delta > 0) {
            if (proration.signum() <= 0 || invoiceService.hasActiveInvoice(InvoiceSourceType.SEAT_CHANGE, seatChangeId)) {
                return;
            }
            invoiceService.issueFromSubscription(new SubscriptionInvoiceRequest(
                    InvoiceSourceType.SEAT_CHANGE, seatChangeId, null, seatChangeId, null,
                    uuid(payload, "partnerId"), optUuid(payload, "endCustomerId"), uuid(payload, "skuId"),
                    "Cambio de asientos +" + delta + " con prorrateo ACT/365", delta, proration,
                    text(payload, "currency")));
        } else if (delta < 0) {
            invoiceService.creditForSubscription(subscriptionId, seatChangeId, proration.negate(),
                    "Cambio de asientos " + delta + " con prorrateo ACT/365");
        }
    }

    public void onSubscriptionCancelled(EventEnvelope event) {
        JsonNode payload = read(event);
        BigDecimal unused = decimal(payload, "unusedAmount");
        if (unused.signum() <= 0) {
            return;
        }
        invoiceService.creditForSubscription(uuid(payload, "subscriptionId"), null, unused,
                "Cancelacion de suscripcion: importe no consumido");
    }

    public void onRenewalCompleted(EventEnvelope event) {
        JsonNode payload = read(event);
        UUID renewalId = uuid(payload, "renewalId");
        if (invoiceService.hasActiveInvoice(InvoiceSourceType.RENEWAL, renewalId)) {
            return;
        }
        invoiceService.issueFromSubscription(new SubscriptionInvoiceRequest(
                InvoiceSourceType.RENEWAL, renewalId, null, null, renewalId,
                uuid(payload, "partnerId"), optUuid(payload, "endCustomerId"), uuid(payload, "skuId"),
                "Renovacion " + payload.path("termMonths").asInt() + " meses x " + payload.path("quantity").asInt() + " asientos",
                payload.path("quantity").asInt(), decimal(payload, "amount"), text(payload, "currency")));
    }

    private JsonNode read(EventEnvelope event) {
        try {
            return objectMapper.readTree(event.payload());
        } catch (JsonProcessingException error) {
            throw new IllegalArgumentException("Payload ilegible para " + event.eventType(), error);
        }
    }

    private static String text(JsonNode payload, String field) {
        String value = payload.path(field).asText(null);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Falta el campo " + field + " en el payload");
        }
        return value;
    }

    private static UUID uuid(JsonNode payload, String field) {
        return UUID.fromString(text(payload, field));
    }

    private static UUID optUuid(JsonNode payload, String field) {
        String value = payload.path(field).asText(null);
        return value == null || value.isBlank() || "null".equals(value) ? null : UUID.fromString(value);
    }

    private static BigDecimal decimal(JsonNode payload, String field) {
        return new BigDecimal(text(payload, field));
    }
}

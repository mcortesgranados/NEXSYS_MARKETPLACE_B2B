package com.nexsys.marketplace.ordering.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.InboxConsumer;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Consumidor de {@code InventoryReserved} en Ordering (WF-28): cuando el inventario resuelve un
 * backorder pide publicar {@code InventoryReserved} con la {@code orderLineId} y la nueva reserva; aqui
 * la linea en {@code BACKORDER} pasa a {@code HELD} y, si ya no queda ninguna en backorder, la orden
 * pasa de {@code CONFIRMED} a {@code ALLOCATED}. Deduplica por inbox ({@code consumer}, {@code eventId})
 * y es idempotente: un evento de una linea que no esta en backorder no hace nada.
 */
@Component
public class BackorderAllocationHandler extends InboxConsumer {

    public static final String CONSUMER = "ordering.backorder-allocation";

    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    public BackorderAllocationHandler(InboxRepository inbox, DeadLetterSink deadLetters,
                                      TransactionTemplate transactions, OrderService orderService,
                                      ObjectMapper objectMapper) {
        super(inbox, deadLetters, transactions);
        this.orderService = orderService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected String consumer() {
        return CONSUMER;
    }

    @Override
    protected String eventType() {
        return "InventoryReserved";
    }

    @Override
    protected int supportedVersion() {
        return 1;
    }

    @Override
    protected void handle(EventEnvelope event) {
        JsonNode payload;
        try {
            payload = objectMapper.readTree(event.payload());
        } catch (JsonProcessingException error) {
            throw new IllegalArgumentException("InventoryReserved con payload ilegible", error);
        }
        String lineId = payload.path("orderLineId").asText(null);
        String reservationId = payload.path("reservationId").asText(null);
        if (lineId == null || reservationId == null || lineId.isBlank() || reservationId.isBlank()) {
            return;
        }
        orderService.applyBackorderReservation(UUID.fromString(lineId), UUID.fromString(reservationId));
    }
}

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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Consumidor de {@code ShipmentDelivered} en Ordering (WF-38): aplica la entrega a la orden
 * ({@code PARTIALLY_FULFILLED} o {@code FULFILLED}) sumando por linea lo que el envio entrego.
 *
 * <p>Deduplica por inbox ({@code consumer}, {@code eventId}): el mismo evento dos veces devuelve
 * {@code DUPLICATE} y no toca la orden; ademas el agregado rechaza una entrega que exceda lo pedido,
 * asi que un segundo evento distinto con la misma cantidad tampoco puede duplicar la historia.</p>
 */
@Component
public class ShipmentDeliveredHandler extends InboxConsumer {

    public static final String CONSUMER = "ordering.shipment-delivered";

    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    public ShipmentDeliveredHandler(InboxRepository inbox, DeadLetterSink deadLetters,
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
        return "ShipmentDelivered";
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
            throw new IllegalArgumentException("ShipmentDelivered con payload ilegible", error);
        }
        String orderId = payload.path("orderId").asText(null);
        if (orderId == null || orderId.isBlank()) {
            return;
        }
        Map<UUID, Integer> deliveredByLine = new LinkedHashMap<>();
        for (JsonNode line : payload.path("lines")) {
            String orderLineId = line.path("orderLineId").asText(null);
            int quantity = line.path("quantity").asInt(0);
            if (orderLineId == null || orderLineId.isBlank() || quantity <= 0) {
                continue;
            }
            deliveredByLine.merge(UUID.fromString(orderLineId), quantity, Integer::sum);
        }
        if (deliveredByLine.isEmpty()) {
            return;
        }
        orderService.applyShipmentDelivery(UUID.fromString(orderId), deliveredByLine, null);
    }
}

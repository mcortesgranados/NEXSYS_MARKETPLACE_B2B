package com.nexsys.marketplace.billing.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.billing.domain.InvoiceSourceType;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.InboxConsumer;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Consumidor Billing de {@code OrderFulfilled} (WF-38, DoD de E11): cuando la orden llega a
 * {@code FULFILLED} por la entrega logistica, emite su factura sin esperar a un disparo manual. Es
 * idempotente por origen: si la orden ya tiene una factura activa (la emitida a mano o una entrega
 * anterior), no hace nada; y el inbox deduplica el mismo evento.
 */
@Component
public class OrderFulfilledBillingHandler extends InboxConsumer {

    public static final String CONSUMER = "billing.order-fulfilled";
    /** Actor de sistema (mismo valor que ActorId.SYSTEM; app no puede depender de shared.api). */
    private static final UUID SYSTEM_ACTOR = new UUID(0L, 0L);

    private final InvoiceService invoiceService;
    private final ObjectMapper objectMapper;

    public OrderFulfilledBillingHandler(InboxRepository inbox, DeadLetterSink deadLetters,
                                        TransactionTemplate transactions, InvoiceService invoiceService,
                                        ObjectMapper objectMapper) {
        super(inbox, deadLetters, transactions);
        this.invoiceService = invoiceService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected String consumer() {
        return CONSUMER;
    }

    @Override
    protected String eventType() {
        return "OrderFulfilled";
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
            throw new IllegalArgumentException("OrderFulfilled con payload ilegible", error);
        }
        String orderId = payload.path("orderId").asText(null);
        if (orderId == null || orderId.isBlank()) {
            return;
        }
        UUID order = UUID.fromString(orderId);
        if (invoiceService.hasActiveInvoice(InvoiceSourceType.ORDER, order)) {
            return;
        }
        invoiceService.issueFromOrder(new IssueInvoiceRequest(order, null), SYSTEM_ACTOR);
    }
}

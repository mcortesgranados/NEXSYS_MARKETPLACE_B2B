package com.nexsys.marketplace.subscriptions.app;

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
 * Consumidor de {@code ProvisioningRequested} (WF-37): ejecuta el saga local de aprovisionamiento de
 * forma idempotente por inbox ({@code consumer}, {@code eventId}); un evento de una suscripcion que ya
 * no esta en {@code PROVISIONING} no hace nada.
 */
@Component
public class ProvisioningSagaHandler extends InboxConsumer {

    public static final String CONSUMER = "subscriptions.provisioning-saga";

    private final SubscriptionService subscriptionService;
    private final ObjectMapper objectMapper;

    public ProvisioningSagaHandler(InboxRepository inbox, DeadLetterSink deadLetters, TransactionTemplate transactions,
                                   SubscriptionService subscriptionService, ObjectMapper objectMapper) {
        super(inbox, deadLetters, transactions);
        this.subscriptionService = subscriptionService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected String consumer() {
        return CONSUMER;
    }

    @Override
    protected String eventType() {
        return "ProvisioningRequested";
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
            throw new IllegalArgumentException("ProvisioningRequested con payload ilegible", error);
        }
        String subscriptionId = payload.path("subscriptionId").asText(null);
        if (subscriptionId == null || subscriptionId.isBlank()) {
            return;
        }
        subscriptionService.handleProvisioningRequested(UUID.fromString(subscriptionId));
    }
}

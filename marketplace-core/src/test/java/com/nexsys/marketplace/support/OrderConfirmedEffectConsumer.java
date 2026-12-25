package com.nexsys.marketplace.support;

import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.InboxConsumer;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Consumidor de prueba de {@code OrderConfirmed} (WF-30): su efecto es insertar una fila en
 * {@code audit_event} dentro de la misma transaccion que el registro del inbox. Sirve para comprobar
 * deduplicacion, DLQ por version futura y rollback atomico del efecto.
 */
public class OrderConfirmedEffectConsumer extends InboxConsumer {

    public static final String CONSUMER = "test.ordering.order-confirmed-projection";
    public static final String EFFECT_ACTION = "test.order-confirmed.projection";

    private final JdbcTemplate jdbc;

    public OrderConfirmedEffectConsumer(InboxRepository inbox, DeadLetterSink deadLetters,
                                        TransactionTemplate transactions, JdbcTemplate jdbc) {
        super(inbox, deadLetters, transactions);
        this.jdbc = jdbc;
    }

    @Override
    protected String consumer() {
        return CONSUMER;
    }

    @Override
    protected String eventType() {
        return "OrderConfirmed";
    }

    @Override
    protected int supportedVersion() {
        return 1;
    }

    @Override
    protected void handle(EventEnvelope event) {
        jdbc.update("""
                INSERT INTO audit_event (id, tenant_id, actor_id, action, resource_type, resource_id, occurred_at)
                VALUES (?, ?, ?, ?, 'SalesOrder', ?, now())
                """,
                UUID.randomUUID(), event.tenantId(), ActorId.SYSTEM, EFFECT_ACTION, event.aggregateId());
    }
}

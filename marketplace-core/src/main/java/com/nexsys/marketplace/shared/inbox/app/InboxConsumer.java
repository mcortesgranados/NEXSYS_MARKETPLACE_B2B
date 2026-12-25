package com.nexsys.marketplace.shared.inbox.app;

import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.events.TopicResolver;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetter;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxMessage;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Objects;

/**
 * Base de los consumidores idempotentes con inbox (WF-30, 05 §3.3).
 *
 * <p>El contrato de entrega es al menos una vez: el transporte (Kafka en WF-40) puede reenviar el mismo
 * evento. Por eso el consumidor inserta primero {@code inbox_message (consumer, event_id)} con
 * {@code ON CONFLICT DO NOTHING} <b>en la misma transaccion</b> que el efecto del manejador. Si la
 * insercion no crea fila, el mensaje ya se proceso y se confirma sin volver a aplicar el efecto. Si el
 * manejador falla, la transaccion se revierte (tampoco queda fila de inbox) y la excepcion sube al
 * transporte para que reintente.</p>
 *
 * <p>Un {@code eventVersion} no soportado (mayor que {@link #supportedVersion()}) o un tipo de evento
 * distinto al del consumidor no se ignoran en silencio: se registran en el inbox como {@code FAILED}
 * con el error y se envian a la DLQ mediante {@link DeadLetterSink}. El mismo camino queda disponible
 * para que el transporte derive el mensaje cuando se agotan sus reintentos.</p>
 */
public abstract class InboxConsumer {

    private static final int MAX_ERROR_LENGTH = 2000;

    private final InboxRepository inbox;
    private final DeadLetterSink deadLetters;
    private final TransactionTemplate transactions;

    protected InboxConsumer(InboxRepository inbox, DeadLetterSink deadLetters, TransactionTemplate transactions) {
        this.inbox = Objects.requireNonNull(inbox, "inbox");
        this.deadLetters = Objects.requireNonNull(deadLetters, "deadLetters");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    /** Nombre estable del consumidor (clave de deduplicacion en {@code inbox_message.consumer}). */
    protected abstract String consumer();

    /** Tipo de evento que consume, tal como viaja en {@code EventEnvelope.eventType()}. */
    protected abstract String eventType();

    /** Version mas alta del evento que este consumidor entiende; versiones futuras van a DLQ. */
    protected abstract int supportedVersion();

    /** Efecto de negocio del mensaje; corre en la misma transaccion que el registro del inbox. */
    protected abstract void handle(EventEnvelope event);

    /** Punto de entrada del transporte. Nunca lanza por duplicados o version desconocida. */
    public final DeliveryOutcome receive(EventEnvelope event) {
        Objects.requireNonNull(event, "event");
        if (!eventType().equals(event.eventType())) {
            return routeToDeadLetter(event, "El consumidor " + consumer() + " no maneja eventos " + event.eventType());
        }
        if (event.eventVersion() < 1 || event.eventVersion() > supportedVersion()) {
            return routeToDeadLetter(event, "eventVersion no soportado: " + event.eventVersion()
                    + " (el consumidor " + consumer() + " soporta hasta la version " + supportedVersion() + ")");
        }
        if (event.tenantId() == null) {
            // Sin tenant no se puede insertar en inbox_message bajo RLS; se deriva a DLQ como evento de plataforma no soportado.
            return routeToDeadLetter(event, "Evento sin tenantId: el consumidor " + consumer() + " solo procesa eventos de negocio");
        }

        // El ambito de tenant se abre ANTES de la transaccion: el gestor fija app.tenant_id al abrirla.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(event.tenantId())) {
            return transactions.execute(status -> {
                boolean fresh = inbox.insertIfAbsent(InboxMessage.processed(
                        consumer(), event.eventId(), event.tenantId(), Instant.now()));
                if (!fresh) {
                    return DeliveryOutcome.DUPLICATE;
                }
                handle(event);
                return DeliveryOutcome.PROCESSED;
            });
        }
    }

    /**
     * Deriva el evento a la DLQ: registra la evidencia {@code FAILED} en el inbox (si no estaba ya) y
     * entrega el mensaje al {@link DeadLetterSink}. Devuelve {@code DUPLICATE} si el evento ya se habia
     * registrado para este consumidor.
     */
    public final DeliveryOutcome routeToDeadLetter(EventEnvelope event, String error) {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(error, "error");
        String safeError = truncate(error);
        if (event.tenantId() != null) {
            boolean fresh;
            try (TenantContextHolder.Scope ignored = TenantContextHolder.open(event.tenantId())) {
                fresh = Boolean.TRUE.equals(transactions.execute(status -> inbox.insertIfAbsent(
                        InboxMessage.failed(consumer(), event.eventId(), event.tenantId(), Instant.now(), safeError))));
            }
            if (!fresh) {
                return DeliveryOutcome.DUPLICATE;
            }
        }
        deadLetters.deadLetter(new DeadLetter(
                consumer(),
                event.eventId(),
                event.tenantId(),
                event.eventType(),
                event.eventVersion(),
                event.payload(),
                TopicResolver.topicFor(event),
                safeError,
                Instant.now()));
        return DeliveryOutcome.DEAD_LETTERED;
    }

    private static String truncate(String error) {
        return error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
    }
}

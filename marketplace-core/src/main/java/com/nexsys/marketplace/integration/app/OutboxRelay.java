package com.nexsys.marketplace.integration.app;

import com.nexsys.marketplace.integration.domain.ClaimedOutboxEvent;
import com.nexsys.marketplace.integration.domain.EventPublisher;
import com.nexsys.marketplace.integration.domain.OutboxRelayStore;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.outbox.domain.OutboxStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Relay del outbox transaccional (WF-30, 05 §3.3).
 *
 * <p>En cada ciclo reclama hasta {@value #BATCH_SIZE} eventos {@code PENDING} vencidos con
 * {@code FOR UPDATE SKIP LOCKED} (la funcion SQL los pasa a {@code PUBLISHING} con un lock de 30 s y
 * confirma el reclamo antes de publicar), publica cada uno con {@code EventPublisher} y, si el broker
 * confirma, marca {@code PUBLISHED} con {@code published_at}. Si la publicacion falla, incrementa
 * {@code retry_count}, guarda {@code last_error} y programa {@code next_attempt_at} con backoff; al
 * llegar a {@value #MAX_ATTEMPTS} pasa a {@code FAILED} y se registra una alerta en el log.</p>
 *
 * <p>Si el proceso muere despues de publicar y antes de marcar, el lock vence y {@link OutboxSweeper}
 * libera la fila para que otro relay la republique: la entrega es al menos una vez y el consumidor
 * deduplica con el inbox. La publicacion ocurre fuera de la transaccion de base de datos: nunca se
 * sostiene una conexion ni un lock de fila mientras se habla con Kafka.</p>
 */
@Service
public class OutboxRelay {

    public static final int BATCH_SIZE = 100;
    public static final int MAX_ATTEMPTS = 10;

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRelayStore store;
    private final EventPublisher publisher;

    public OutboxRelay(OutboxRelayStore store, EventPublisher publisher) {
        this.store = store;
        this.publisher = publisher;
    }

    /** Un ciclo con el reloj del sistema. */
    public RelayRun relayOnce() {
        return relayOnce(Instant.now());
    }

    /** Un ciclo con reloj explicito (pruebas deterministas de backoff y lock). */
    public RelayRun relayOnce(Instant now) {
        List<ClaimedOutboxEvent> claimed = store.claim(now, BATCH_SIZE);
        int published = 0;
        int failed = 0;
        for (ClaimedOutboxEvent item : claimed) {
            EventEnvelope event = item.envelope();
            try {
                publisher.publish(event);
            } catch (RuntimeException failure) {
                failed += recordFailure(item, now, failure);
                continue;
            }
            try {
                if (store.markPublished(event.eventId(), now)) {
                    published++;
                } else {
                    log.warn("outbox-mark-lost eventId={} eventType={}: la fila ya no estaba en PUBLISHING; "
                            + "el sweeper y el inbox cubren la republicacion", event.eventId(), event.eventType());
                }
            } catch (RuntimeException persistenceFailure) {
                // El evento ya salio al broker pero no se pudo marcar; el lock vencera y otro relay republicara.
                log.error("outbox-mark-failed eventId={} eventType={}: no se pudo marcar PUBLISHED; se republicara",
                        event.eventId(), event.eventType(), persistenceFailure);
            }
        }
        if (!claimed.isEmpty()) {
            log.info("outbox-relay claimed={} published={} failed={}", claimed.size(), published, failed);
        }
        return new RelayRun(claimed.size(), published, failed);
    }

    private int recordFailure(ClaimedOutboxEvent item, Instant now, RuntimeException failure) {
        EventEnvelope event = item.envelope();
        String error = describe(failure);
        int attempt = item.retryCount() + 1;
        try {
            Optional<OutboxStatus> result = store.markFailed(event.eventId(), now, error, MAX_ATTEMPTS);
            if (result.isEmpty()) {
                log.warn("outbox-failure-lost eventId={} eventType={}: la fila ya no estaba en PUBLISHING",
                        event.eventId(), event.eventType());
                return 0;
            }
            if (result.get() == OutboxStatus.FAILED) {
                log.error("outbox-failed eventId={} eventType={} tenantId={} attempts={} error={}",
                        event.eventId(), event.eventType(), event.tenantId(), attempt, error);
                return 1;
            }
            log.warn("outbox-retry eventId={} eventType={} attempts={} error={}",
                    event.eventId(), event.eventType(), attempt, error);
            return 0;
        } catch (RuntimeException persistenceFailure) {
            log.error("outbox-failure-not-recorded eventId={} eventType={}",
                    event.eventId(), event.eventType(), persistenceFailure);
            return 0;
        }
    }

    private static String describe(RuntimeException failure) {
        String message = failure.getMessage();
        String text = failure.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
        return text.length() <= 1500 ? text : text.substring(0, 1500);
    }

    /** Resumen de un ciclo del relay. */
    public record RelayRun(int claimed, int published, int failed) {
    }
}

package com.nexsys.marketplace.integration.app;

import com.nexsys.marketplace.integration.domain.OutboxRelayStore;
import com.nexsys.marketplace.integration.domain.SweptOutboxEvent;
import com.nexsys.marketplace.shared.outbox.domain.OutboxStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Job {@code outbox-sweeper} (WF-30, 05 §5.3): cada 30 s libera los eventos que quedaron en
 * {@code PUBLISHING} con el lock vencido hace mas de 2 minutos (relay muerto entre reclamar y
 * confirmar). Los devuelve a {@code PENDING} con {@code next_attempt_at} recalculado, o los pasa a
 * {@code FAILED} si ya agotaron los 10 intentos. Trabaja en lotes de {@value #BATCH_SIZE} con
 * {@code SKIP LOCKED}, de modo que varios sweepers pueden correr a la vez.
 */
@Service
public class OutboxSweeper {

    public static final int BATCH_SIZE = 500;
    public static final int MAX_ATTEMPTS = 10;

    private static final Logger log = LoggerFactory.getLogger(OutboxSweeper.class);

    private final OutboxRelayStore store;

    public OutboxSweeper(OutboxRelayStore store) {
        this.store = store;
    }

    public SweepRun sweepOnce() {
        return sweepOnce(Instant.now());
    }

    public SweepRun sweepOnce(Instant now) {
        List<SweptOutboxEvent> swept = store.sweepOrphans(now, BATCH_SIZE, MAX_ATTEMPTS);
        int failed = 0;
        for (SweptOutboxEvent event : swept) {
            if (event.status() == OutboxStatus.FAILED) {
                failed++;
                log.error("outbox-sweeper-failed eventId={} attempts={}: lock huerfano y reintentos agotados",
                        event.eventId(), MAX_ATTEMPTS);
            }
        }
        if (!swept.isEmpty()) {
            log.warn("outbox-sweeper-swept released={} failed={}", swept.size() - failed, failed);
        }
        return new SweepRun(swept.size(), failed);
    }

    /** Resumen de un barrido. */
    public record SweepRun(int swept, int failed) {
    }
}

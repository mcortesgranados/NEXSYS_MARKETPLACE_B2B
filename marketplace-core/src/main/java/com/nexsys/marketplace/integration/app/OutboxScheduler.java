package com.nexsys.marketplace.integration.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Disparadores programados del relay y del sweeper (WF-30).
 *
 * <p>Se apagan con {@code nexsys.outbox.scheduling-enabled=false}, que es lo que hacen las pruebas
 * para ejecutar los ciclos de forma determinista. Cada tick atrapa sus errores: un fallo de base de
 * datos no debe detener los siguientes ciclos.</p>
 */
@Component
@ConditionalOnProperty(name = "nexsys.outbox.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class OutboxScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxScheduler.class);

    private final OutboxRelay relay;
    private final OutboxSweeper sweeper;

    public OutboxScheduler(OutboxRelay relay, OutboxSweeper sweeper) {
        this.relay = relay;
        this.sweeper = sweeper;
    }

    @Scheduled(
            fixedDelayString = "${nexsys.outbox.relay.interval-ms:1000}",
            initialDelayString = "${nexsys.outbox.relay.initial-delay-ms:1000}")
    public void runRelay() {
        try {
            relay.relayOnce();
        } catch (RuntimeException failure) {
            log.error("outbox-relay fallo el ciclo programado; el siguiente tick reintenta", failure);
        }
    }

    @Scheduled(
            fixedDelayString = "${nexsys.outbox.sweeper.interval-ms:30000}",
            initialDelayString = "${nexsys.outbox.sweeper.initial-delay-ms:30000}")
    public void runSweeper() {
        try {
            sweeper.sweepOnce();
        } catch (RuntimeException failure) {
            log.error("outbox-sweeper fallo el ciclo programado; el siguiente tick reintenta", failure);
        }
    }
}

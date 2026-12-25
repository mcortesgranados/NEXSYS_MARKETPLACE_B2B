package com.nexsys.marketplace.shared.outbox.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia del outbox. El relay (WF-30) agrega aqui sus operaciones de reclamo. */
public interface OutboxRepository {

    OutboxEvent save(OutboxEvent event);

    Optional<OutboxEvent> findById(UUID id);

    /**
     * Siguiente {@code aggregateVersion} del agregado dentro del tenant: {@code max + 1}, empezando en 1.
     * Debe llamarse dentro de la transaccion del caso de uso y serializa a los escritores concurrentes
     * del mismo agregado, de modo que dos eventos del mismo agregado nunca comparten version.
     */
    int nextAggregateVersion(UUID tenantId, UUID aggregateId);
}

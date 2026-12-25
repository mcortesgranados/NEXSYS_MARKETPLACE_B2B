package com.nexsys.marketplace.shared.outbox.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia del outbox. El relay (WF-30) agrega aqui sus operaciones de reclamo. */
public interface OutboxRepository {

    OutboxEvent save(OutboxEvent event);

    Optional<OutboxEvent> findById(UUID id);
}

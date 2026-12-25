package com.nexsys.marketplace.shared.idempotency.domain;

import java.time.Instant;
import java.util.Optional;

public interface IdempotencyRepository {

    IdempotencyRecord save(IdempotencyRecord record);

    /** Persiste y fuerza el flush: el conflicto de PK de una clave concurrente debe saltar aqui. */
    IdempotencyRecord saveAndFlush(IdempotencyRecord record);

    Optional<IdempotencyRecord> findById(IdempotencyKey id);

    /** Borra hasta {@code limit} registros con {@code expires_at < now}; devuelve cuantos borro. */
    int purgeExpired(Instant now, int limit);
}

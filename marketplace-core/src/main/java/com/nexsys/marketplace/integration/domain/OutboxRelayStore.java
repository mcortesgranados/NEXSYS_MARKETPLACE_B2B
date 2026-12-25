package com.nexsys.marketplace.integration.domain;

import com.nexsys.marketplace.shared.outbox.domain.OutboxStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de las operaciones del relay y del sweeper sobre {@code outbox_event} (WF-30).
 *
 * <p>El relay corre sin contexto de tenant y cruza tenants; como la tabla tiene RLS FORCE, estas
 * operaciones se implementan con funciones SQL {@code SECURITY DEFINER} (V14_1) que reclaman con
 * {@code FOR UPDATE SKIP LOCKED} y aplican las transiciones de estado de forma atomica.</p>
 */
public interface OutboxRelayStore {

    /** PENDING con {@code next_attempt_at} vencido -> PUBLISHING con lock de 30 s; lote de hasta {@code limit}. */
    List<ClaimedOutboxEvent> claim(Instant now, int limit);

    /** PUBLISHING -> PUBLISHED con {@code published_at}. {@code false} si la fila ya no estaba en PUBLISHING. */
    boolean markPublished(UUID eventId, Instant now);

    /**
     * Registra un intento fallido de publicacion: incrementa {@code retry_count}, guarda {@code error} y
     * programa {@code next_attempt_at} con backoff; al llegar a {@code maxRetries} pasa a FAILED.
     * Devuelve el estado resultante, o vacio si la fila ya no estaba en PUBLISHING.
     */
    Optional<OutboxStatus> markFailed(UUID eventId, Instant now, String error, int maxRetries);

    /**
     * Libera eventos PUBLISHING cuyo lock vencio hace mas de 2 minutos: vuelven a PENDING con
     * {@code next_attempt_at} recalculado, o pasan a FAILED si agotan {@code maxRetries}.
     */
    List<SweptOutboxEvent> sweepOrphans(Instant now, int limit, int maxRetries);
}

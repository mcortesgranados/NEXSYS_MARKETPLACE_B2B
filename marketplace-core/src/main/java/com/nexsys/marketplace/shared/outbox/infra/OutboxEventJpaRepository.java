package com.nexsys.marketplace.shared.outbox.infra;

import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia del outbox. */
public interface OutboxEventJpaRepository extends JpaRepository<OutboxEvent, UUID> {

    /** Busqueda por id acotada al tenant (WF-13, defensa en profundidad ademas de la RLS). */
    Optional<OutboxEvent> findByTenantIdAndId(UUID tenantId, UUID id);
}

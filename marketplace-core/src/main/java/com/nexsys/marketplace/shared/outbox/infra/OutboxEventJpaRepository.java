package com.nexsys.marketplace.shared.outbox.infra;

import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Detalle tecnico de persistencia del outbox. */
public interface OutboxEventJpaRepository extends JpaRepository<OutboxEvent, UUID> {
}

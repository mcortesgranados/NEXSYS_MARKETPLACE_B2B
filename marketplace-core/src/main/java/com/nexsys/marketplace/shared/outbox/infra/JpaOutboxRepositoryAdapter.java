package com.nexsys.marketplace.shared.outbox.infra;

import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import com.nexsys.marketplace.shared.outbox.domain.OutboxRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaOutboxRepositoryAdapter implements OutboxRepository {

    private final OutboxEventJpaRepository jpa;

    public JpaOutboxRepositoryAdapter(OutboxEventJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public OutboxEvent save(OutboxEvent event) {
        return jpa.save(event);
    }

    @Override
    public Optional<OutboxEvent> findById(UUID id) {
        return jpa.findById(id);
    }
}

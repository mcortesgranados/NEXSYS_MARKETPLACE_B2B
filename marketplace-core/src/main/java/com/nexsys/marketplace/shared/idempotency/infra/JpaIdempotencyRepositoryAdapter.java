package com.nexsys.marketplace.shared.idempotency.infra;

import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyKey;
import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyRecord;
import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public class JpaIdempotencyRepositoryAdapter implements IdempotencyRepository {

    private final IdempotencyRecordJpaRepository jpa;

    public JpaIdempotencyRepositoryAdapter(IdempotencyRecordJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public IdempotencyRecord save(IdempotencyRecord record) {
        return jpa.save(record);
    }

    @Override
    public IdempotencyRecord saveAndFlush(IdempotencyRecord record) {
        return jpa.saveAndFlush(record);
    }

    @Override
    public Optional<IdempotencyRecord> findById(IdempotencyKey id) {
        return jpa.findById(id);
    }

    @Override
    public int purgeExpired(Instant now, int limit) {
        return jpa.purgeExpired(now, limit);
    }
}

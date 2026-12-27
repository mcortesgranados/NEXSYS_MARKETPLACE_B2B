package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

public interface QuoteRepository {

    Quote save(Quote quote);

    Optional<Quote> findById(UUID id);

    Optional<Quote> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Siguiente numero de cotizacion del tenant (1, 2, ...); la unicidad la garantiza UNIQUE (tenant_id, number). */
    Integer nextNumber(UUID tenantId);
}

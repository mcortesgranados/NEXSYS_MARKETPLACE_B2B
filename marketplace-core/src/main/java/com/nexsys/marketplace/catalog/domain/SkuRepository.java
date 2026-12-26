package com.nexsys.marketplace.catalog.domain;

import java.util.Optional;
import java.util.UUID;

/** Lectura de {@link Sku} por id dentro del tenant (WF-10); el adaptador JPA vive en {@code catalog.infra}. */
public interface SkuRepository {

    Optional<Sku> findById(UUID tenantId, UUID id);
}

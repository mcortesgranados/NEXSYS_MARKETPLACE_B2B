package com.nexsys.marketplace.logistics.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link Rma}; el adaptador JPA vive en {@code logistics.infra}. */
public interface RmaRepository {

    Optional<Rma> findById(UUID id);

    Rma save(Rma rma);

    List<Rma> findByOrderId(UUID orderId);

    /** RMAs del tenant, mas recientes primero (listado). */
    List<Rma> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}

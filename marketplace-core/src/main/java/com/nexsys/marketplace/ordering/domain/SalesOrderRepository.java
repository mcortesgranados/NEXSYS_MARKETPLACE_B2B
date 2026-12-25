package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link SalesOrder}; el adaptador JPA vive en {@code ordering.infra}. */
public interface SalesOrderRepository {

    Optional<SalesOrder> findById(UUID id);

    SalesOrder save(SalesOrder order);
}

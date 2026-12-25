package com.nexsys.marketplace.pricing.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link PriceList}; el adaptador JPA vive en {@code pricing.infra}. */
public interface PriceListRepository {

    Optional<PriceList> findById(UUID id);

    PriceList save(PriceList priceList);

    List<PriceList> findByTenantIdOrderByName(UUID tenantId);
}

package com.nexsys.marketplace.pricing.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de repositorio de {@link PriceRule}; el adaptador JPA vive en {@code pricing.infra}. */
public interface PriceRuleRepository {

    List<PriceRule> findByPriceListId(UUID tenantId, UUID priceListId);

    PriceRule save(PriceRule rule);
}

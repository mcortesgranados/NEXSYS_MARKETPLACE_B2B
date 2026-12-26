package com.nexsys.marketplace.pricing.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link PriceCalculation}; el adaptador JPA vive en {@code pricing.infra}. */
public interface PriceCalculationRepository {

    PriceCalculation save(PriceCalculation calculation);

    Optional<PriceCalculation> findById(UUID tenantId, UUID id);
}

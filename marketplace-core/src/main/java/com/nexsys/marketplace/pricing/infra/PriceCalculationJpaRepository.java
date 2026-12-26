package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.PriceCalculation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PriceCalculationJpaRepository extends JpaRepository<PriceCalculation, UUID> {

    Optional<PriceCalculation> findByTenantIdAndId(UUID tenantId, UUID id);
}

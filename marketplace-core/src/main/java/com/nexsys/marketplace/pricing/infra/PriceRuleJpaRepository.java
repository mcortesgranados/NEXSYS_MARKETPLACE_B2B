package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.PriceRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PriceRuleJpaRepository extends JpaRepository<PriceRule, UUID> {

    List<PriceRule> findByTenantIdAndPriceListId(UUID tenantId, UUID priceListId);
}

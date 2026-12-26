package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.PriceRule;
import com.nexsys.marketplace.pricing.domain.PriceRuleRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class JpaPriceRuleRepositoryAdapter implements PriceRuleRepository {

    private final PriceRuleJpaRepository repository;

    public JpaPriceRuleRepositoryAdapter(PriceRuleJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<PriceRule> findByPriceListId(UUID tenantId, UUID priceListId) {
        return repository.findByTenantIdAndPriceListId(tenantId, priceListId);
    }

    @Override
    public PriceRule save(PriceRule rule) {
        return repository.saveAndFlush(rule);
    }
}

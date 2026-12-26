package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.PriceCalculation;
import com.nexsys.marketplace.pricing.domain.PriceCalculationRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaPriceCalculationRepositoryAdapter implements PriceCalculationRepository {

    private final PriceCalculationJpaRepository repository;

    public JpaPriceCalculationRepositoryAdapter(PriceCalculationJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public PriceCalculation save(PriceCalculation calculation) {
        return repository.saveAndFlush(calculation);
    }

    @Override
    public Optional<PriceCalculation> findById(UUID tenantId, UUID id) {
        return repository.findByTenantIdAndId(tenantId, id);
    }
}

package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.PriceList;
import com.nexsys.marketplace.pricing.domain.PriceListRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaPriceListRepositoryAdapter implements PriceListRepository {

    private final PriceListJpaRepository jpa;

    public JpaPriceListRepositoryAdapter(PriceListJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<PriceList> findById(UUID id) {
        return jpa.findById(id);
    }

    @Override
    public PriceList save(PriceList priceList) {
        return jpa.save(priceList);
    }

    @Override
    public List<PriceList> findByTenantIdOrderByName(UUID tenantId) {
        return jpa.findByTenantIdOrderByNameAsc(tenantId);
    }
}

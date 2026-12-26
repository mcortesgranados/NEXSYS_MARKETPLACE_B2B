package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.DiscountPolicy;
import com.nexsys.marketplace.pricing.domain.DiscountPolicyRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class JpaDiscountPolicyRepositoryAdapter implements DiscountPolicyRepository {

    private final DiscountPolicyJpaRepository repository;

    public JpaDiscountPolicyRepositoryAdapter(DiscountPolicyJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<DiscountPolicy> findActive(UUID tenantId) {
        return repository.findByTenantIdAndActiveTrue(tenantId);
    }

    @Override
    public DiscountPolicy save(DiscountPolicy policy) {
        return repository.saveAndFlush(policy);
    }
}

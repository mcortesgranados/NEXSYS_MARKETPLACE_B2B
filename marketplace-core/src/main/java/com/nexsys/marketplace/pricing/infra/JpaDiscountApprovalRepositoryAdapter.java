package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.DiscountApproval;
import com.nexsys.marketplace.pricing.domain.DiscountApprovalRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaDiscountApprovalRepositoryAdapter implements DiscountApprovalRepository {

    private final DiscountApprovalJpaRepository repository;

    public JpaDiscountApprovalRepositoryAdapter(DiscountApprovalJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public DiscountApproval save(DiscountApproval approval) {
        return repository.saveAndFlush(approval);
    }

    @Override
    public Optional<DiscountApproval> findById(UUID tenantId, UUID id) {
        return repository.findByTenantIdAndId(tenantId, id);
    }
}

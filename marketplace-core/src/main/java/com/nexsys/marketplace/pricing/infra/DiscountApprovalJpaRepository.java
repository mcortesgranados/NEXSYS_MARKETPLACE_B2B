package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.DiscountApproval;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DiscountApprovalJpaRepository extends JpaRepository<DiscountApproval, UUID> {

    Optional<DiscountApproval> findByTenantIdAndId(UUID tenantId, UUID id);
}

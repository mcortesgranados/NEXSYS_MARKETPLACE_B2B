package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.DiscountPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DiscountPolicyJpaRepository extends JpaRepository<DiscountPolicy, UUID> {

    List<DiscountPolicy> findByTenantIdAndActiveTrue(UUID tenantId);
}

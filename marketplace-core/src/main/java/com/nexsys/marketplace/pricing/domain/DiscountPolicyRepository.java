package com.nexsys.marketplace.pricing.domain;

import java.util.List;
import java.util.UUID;

public interface DiscountPolicyRepository {

    List<DiscountPolicy> findActive(UUID tenantId);

    DiscountPolicy save(DiscountPolicy policy);
}

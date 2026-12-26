package com.nexsys.marketplace.pricing.domain;

import java.util.Optional;
import java.util.UUID;

public interface DiscountApprovalRepository {

    DiscountApproval save(DiscountApproval approval);

    Optional<DiscountApproval> findById(UUID tenantId, UUID id);
}

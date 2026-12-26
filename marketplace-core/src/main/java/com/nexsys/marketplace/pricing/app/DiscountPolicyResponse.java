package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.DiscountPolicy;

import java.util.UUID;

public record DiscountPolicyResponse(UUID id, String role, UUID partnerId, UUID manufacturerId,
                                     String maxDiscountPercent, String approvalThresholdPercent, boolean active) {

    public static DiscountPolicyResponse from(DiscountPolicy policy) {
        return new DiscountPolicyResponse(policy.getId(), policy.getRole(), policy.getPartnerId(),
                policy.getManufacturerId(), policy.getMaxDiscountPercent().toPlainString(),
                policy.getApprovalThresholdPercent().toPlainString(), policy.isActive());
    }
}

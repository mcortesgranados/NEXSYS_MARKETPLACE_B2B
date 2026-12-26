package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.DiscountApproval;

import java.util.UUID;

public record DiscountApprovalResponse(UUID id, UUID priceCalculationId, UUID partnerId, UUID skuId,
                                       String requestedDiscountPercent, String allowedDiscountPercent, String status,
                                       UUID requestedBy, String requestedAt, UUID decidedBy, String decidedAt,
                                       String reason) {

    public static DiscountApprovalResponse from(DiscountApproval approval) {
        return new DiscountApprovalResponse(approval.getId(), approval.getPriceCalculationId(), approval.getPartnerId(),
                approval.getSkuId(), approval.getRequestedDiscountPercent().toPlainString(),
                approval.getAllowedDiscountPercent().toPlainString(), approval.getStatus().name(),
                approval.getRequestedBy(), approval.getRequestedAt().toString(), approval.getDecidedBy(),
                approval.getDecidedAt() == null ? null : approval.getDecidedAt().toString(), approval.getReason());
    }
}

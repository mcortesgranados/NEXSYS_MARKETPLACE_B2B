package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.inventory.domain.Backorder;

import java.util.UUID;

public record BackorderResponse(UUID id, UUID orderId, UUID orderLineId, UUID skuId, int quantity, String status) {

    public static BackorderResponse from(Backorder backorder) {
        return new BackorderResponse(backorder.getId(), backorder.getOrderId(), backorder.getOrderLineId(),
                backorder.getSkuId(), backorder.getQuantity(), backorder.getStatus().name());
    }
}

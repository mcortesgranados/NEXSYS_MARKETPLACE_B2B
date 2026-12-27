package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.inventory.domain.StockItem;

import java.util.UUID;

public record StockResponse(UUID stockItemId, UUID nodeId, UUID skuId, int onHand, int reserved, int allocated,
                            int safetyStock, int atp) {

    public static StockResponse from(StockItem item) {
        return new StockResponse(item.getId(), item.getNodeId(), item.getSkuId(), item.getOnHand(), item.getReserved(),
                item.getAllocated(), item.getSafetyStock(), item.atp());
    }
}

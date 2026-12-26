package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.BundleItem;

import java.util.UUID;

/** Linea de un bundle en la vista HTTP (WF-10). */
public record BundleItemResponse(UUID id, UUID skuId, int quantity) {

    public static BundleItemResponse from(BundleItem item) {
        return new BundleItemResponse(item.getId(), item.getSkuId(), item.getQuantity());
    }
}

package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.Bundle;

import java.util.List;
import java.util.UUID;

/** Vista HTTP de un bundle con sus lineas (WF-10). */
public record BundleResponse(UUID id, UUID productId, String name, String status, List<BundleItemResponse> items) {

    public static BundleResponse from(Bundle bundle) {
        return new BundleResponse(bundle.getId(), bundle.getProductId(), bundle.getName(), bundle.getStatus().name(),
                bundle.getItems().stream().map(BundleItemResponse::from).toList());
    }
}

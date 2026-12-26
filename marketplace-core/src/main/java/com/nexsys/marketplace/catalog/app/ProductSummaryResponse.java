package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.Product;

import java.time.Instant;
import java.util.UUID;

/** Vista HTTP resumida de un producto para listados (WF-10). */
public record ProductSummaryResponse(UUID id, UUID catalogId, UUID manufacturerId, UUID categoryId, String type,
                                     String status, String name, Instant publishedAt, Instant updatedAt,
                                     Instant createdAt, long version) {

    public static ProductSummaryResponse from(Product product) {
        return new ProductSummaryResponse(product.getId(), product.getCatalogId(), product.getManufacturerId(),
                product.getCategoryId(), product.getType().name(), product.getStatus().name(), product.getName(),
                product.getPublishedAt(), product.getUpdatedAt(), product.getCreatedAt(), product.getVersion());
    }
}

package com.nexsys.marketplace.pricing.domain;

import java.util.UUID;

/** Contexto del SKU para decidir si una regla aplica (WF-16): SKU, producto, categoria, fabricante y cantidad. */
public record PriceContext(UUID skuId, UUID productId, UUID categoryId, UUID manufacturerId, int quantity) {
}

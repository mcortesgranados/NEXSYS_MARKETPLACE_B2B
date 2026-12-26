package com.nexsys.marketplace.catalog.app;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Vista HTTP completa de un producto (WF-10): SKU con sus atributos normalizados, bundles y documentos. */
public record ProductResponse(UUID id, UUID catalogId, UUID manufacturerId, UUID categoryId, String type,
                              String status, String name, String description, Instant createdAt, Instant updatedAt,
                              Instant publishedAt, long version, List<SkuResponse> skus,
                              List<BundleResponse> bundles, List<ProductDocumentResponse> documents) {
}

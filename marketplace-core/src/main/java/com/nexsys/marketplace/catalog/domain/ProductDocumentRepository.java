package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de {@link ProductDocument} (WF-10). */
public interface ProductDocumentRepository {

    ProductDocument save(ProductDocument document);

    List<ProductDocument> findByProductId(UUID tenantId, UUID productId);
}

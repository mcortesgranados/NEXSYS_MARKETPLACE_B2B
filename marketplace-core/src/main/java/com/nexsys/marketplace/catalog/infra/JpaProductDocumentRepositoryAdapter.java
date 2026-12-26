package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.ProductDocument;
import com.nexsys.marketplace.catalog.domain.ProductDocumentRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link ProductDocumentRepository} (WF-10). */
@Repository
public class JpaProductDocumentRepositoryAdapter implements ProductDocumentRepository {

    private final ProductDocumentJpaRepository jpa;

    public JpaProductDocumentRepositoryAdapter(ProductDocumentJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ProductDocument save(ProductDocument document) {
        return jpa.saveAndFlush(document);
    }

    @Override
    public List<ProductDocument> findByProductId(UUID tenantId, UUID productId) {
        return jpa.findByTenantIdAndProductIdOrderByCreatedAtAsc(tenantId, productId);
    }
}

package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.ProductDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface ProductDocumentJpaRepository extends JpaRepository<ProductDocument, UUID> {

    List<ProductDocument> findByTenantIdAndProductIdOrderByCreatedAtAsc(UUID tenantId, UUID productId);
}

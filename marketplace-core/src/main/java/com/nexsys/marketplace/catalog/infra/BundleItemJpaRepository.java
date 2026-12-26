package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.BundleEdge;
import com.nexsys.marketplace.catalog.domain.BundleItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface BundleItemJpaRepository extends JpaRepository<BundleItem, UUID> {

    @Query("""
            select new com.nexsys.marketplace.catalog.domain.BundleEdge(b.bundle.productId, s.product.id)
              from BundleItem b, Sku s
             where s.id = b.skuId
               and b.tenantId = :tenantId
            """)
    List<BundleEdge> edges(@Param("tenantId") UUID tenantId);
}

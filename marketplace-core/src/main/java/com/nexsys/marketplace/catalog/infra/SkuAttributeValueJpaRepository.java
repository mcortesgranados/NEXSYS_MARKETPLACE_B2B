package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.SkuAttributeValue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface SkuAttributeValueJpaRepository extends JpaRepository<SkuAttributeValue, UUID> {

    List<SkuAttributeValue> findByTenantIdAndSkuIdOrderByCreatedAtAsc(UUID tenantId, UUID skuId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from SkuAttributeValue v where v.tenantId = :tenantId and v.skuId = :skuId")
    int deleteByTenantIdAndSkuId(@Param("tenantId") UUID tenantId, @Param("skuId") UUID skuId);
}

package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.SkuAttributeValue;
import com.nexsys.marketplace.catalog.domain.SkuAttributeValueRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link SkuAttributeValueRepository} (WF-10). */
@Repository
public class JpaSkuAttributeValueRepositoryAdapter implements SkuAttributeValueRepository {

    private final SkuAttributeValueJpaRepository jpa;

    public JpaSkuAttributeValueRepositoryAdapter(SkuAttributeValueJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public List<SkuAttributeValue> saveAll(List<SkuAttributeValue> values) {
        return jpa.saveAllAndFlush(values);
    }

    @Override
    public List<SkuAttributeValue> findBySkuId(UUID tenantId, UUID skuId) {
        return jpa.findByTenantIdAndSkuIdOrderByCreatedAtAsc(tenantId, skuId);
    }

    @Override
    public int deleteBySkuId(UUID tenantId, UUID skuId) {
        return jpa.deleteByTenantIdAndSkuId(tenantId, skuId);
    }
}

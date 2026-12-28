package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.SupplierProduct;
import com.nexsys.marketplace.network.domain.SupplierProductRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link SupplierProductRepository} (WF-06). */
@Repository
public class JpaSupplierProductRepositoryAdapter implements SupplierProductRepository {

    private final SupplierProductJpaRepository jpa;

    public JpaSupplierProductRepositoryAdapter(SupplierProductJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public SupplierProduct save(SupplierProduct product) {
        return jpa.saveAndFlush(product);
    }

    @Override
    public List<SupplierProduct> findBySupplierId(UUID tenantId, UUID supplierId) {
        return jpa.findByTenantIdAndSupplierIdOrderByNameAsc(tenantId, supplierId);
    }

    @Override
    public boolean existsBySupplierSku(UUID tenantId, UUID supplierId, String supplierSku) {
        return jpa.existsByTenantIdAndSupplierIdAndSupplierSku(tenantId, supplierId, supplierSku);
    }

    @Override
    public List<SupplierProduct> findBySku(UUID tenantId, UUID skuId) {
        return jpa.findByTenantIdAndSkuIdAndStatusOrderByUnitCostAsc(tenantId, skuId,
                com.nexsys.marketplace.network.domain.SupplierProductStatus.ACTIVE);
    }
}


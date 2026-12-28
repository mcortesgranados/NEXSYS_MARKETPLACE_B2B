package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.SupplierProduct;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface SupplierProductJpaRepository extends JpaRepository<SupplierProduct, UUID> {

    List<SupplierProduct> findByTenantIdAndSupplierIdOrderByNameAsc(UUID tenantId, UUID supplierId);

    boolean existsByTenantIdAndSupplierIdAndSupplierSku(UUID tenantId, UUID supplierId, String supplierSku);

    List<SupplierProduct> findByTenantIdAndSkuIdAndStatusOrderByUnitCostAsc(UUID tenantId, UUID skuId,
                                                                          com.nexsys.marketplace.network.domain.SupplierProductStatus status);
}


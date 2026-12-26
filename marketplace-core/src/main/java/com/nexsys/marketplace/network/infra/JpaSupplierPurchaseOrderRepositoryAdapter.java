package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.SupplierPurchaseOrder;
import com.nexsys.marketplace.network.domain.SupplierPurchaseOrderRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link SupplierPurchaseOrderRepository} (WF-06). */
@Repository
public class JpaSupplierPurchaseOrderRepositoryAdapter implements SupplierPurchaseOrderRepository {

    private final SupplierPurchaseOrderJpaRepository jpa;

    public JpaSupplierPurchaseOrderRepositoryAdapter(SupplierPurchaseOrderJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public SupplierPurchaseOrder save(SupplierPurchaseOrder purchaseOrder) {
        return jpa.saveAndFlush(purchaseOrder);
    }

    @Override
    public Optional<SupplierPurchaseOrder> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }
}


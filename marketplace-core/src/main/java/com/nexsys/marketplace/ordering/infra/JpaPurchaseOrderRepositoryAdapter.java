package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.PurchaseOrder;
import com.nexsys.marketplace.ordering.domain.PurchaseOrderRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link PurchaseOrderRepository} (WF-28). */
@Repository
public class JpaPurchaseOrderRepositoryAdapter implements PurchaseOrderRepository {

    private final PurchaseOrderJpaRepository jpa;

    public JpaPurchaseOrderRepositoryAdapter(PurchaseOrderJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public PurchaseOrder save(PurchaseOrder order) {
        return jpa.save(order);
    }

    @Override
    public Optional<PurchaseOrder> findById(UUID id) {
        return jpa.findByTenantIdAndId(com.nexsys.marketplace.shared.tenant.TenantContextHolder.require(), id);
    }

    @Override
    public List<PurchaseOrder> findByTenantId(UUID tenantId) {
        return jpa.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    @Override
    public List<PurchaseOrder> findByOrderId(UUID tenantId, UUID orderId) {
        return jpa.findByTenantIdAndOrderIdOrderByCreatedAtAsc(tenantId, orderId);
    }

    @Override
    public long countByTenantId(UUID tenantId) {
        return jpa.countByTenantId(tenantId);
    }
}

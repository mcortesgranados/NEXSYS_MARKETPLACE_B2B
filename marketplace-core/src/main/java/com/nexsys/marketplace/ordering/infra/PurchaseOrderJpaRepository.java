package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.PurchaseOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link PurchaseOrder} (WF-28). */
public interface PurchaseOrderJpaRepository extends JpaRepository<PurchaseOrder, UUID> {

    Optional<PurchaseOrder> findByTenantIdAndId(UUID tenantId, UUID id);

    List<PurchaseOrder> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<PurchaseOrder> findByTenantIdAndOrderIdOrderByCreatedAtAsc(UUID tenantId, UUID orderId);

    long countByTenantId(UUID tenantId);
}

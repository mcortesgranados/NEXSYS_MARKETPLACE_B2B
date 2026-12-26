package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.SupplierPurchaseOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface SupplierPurchaseOrderJpaRepository extends JpaRepository<SupplierPurchaseOrder, UUID> {

    Optional<SupplierPurchaseOrder> findByTenantIdAndId(UUID tenantId, UUID id);
}


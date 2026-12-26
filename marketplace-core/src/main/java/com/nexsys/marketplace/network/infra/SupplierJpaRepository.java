package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface SupplierJpaRepository extends JpaRepository<Supplier, UUID> {

    Optional<Supplier> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Supplier> findByTenantIdOrderByCodeAsc(UUID tenantId);

    boolean existsByTenantIdAndCode(UUID tenantId, String code);
}


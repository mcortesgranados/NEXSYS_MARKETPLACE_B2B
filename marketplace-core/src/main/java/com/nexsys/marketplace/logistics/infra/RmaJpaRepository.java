package com.nexsys.marketplace.logistics.infra;

import com.nexsys.marketplace.logistics.domain.Rma;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link Rma}; las busquedas van acotadas al tenant. */
public interface RmaJpaRepository extends JpaRepository<Rma, UUID> {

    Optional<Rma> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Rma> findByTenantIdAndOrderIdOrderByCreatedAtAsc(UUID tenantId, UUID orderId);

    List<Rma> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}

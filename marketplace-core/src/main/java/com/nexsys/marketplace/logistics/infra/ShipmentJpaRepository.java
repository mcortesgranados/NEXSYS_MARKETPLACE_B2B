package com.nexsys.marketplace.logistics.infra;

import com.nexsys.marketplace.logistics.domain.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link Shipment}; las busquedas van acotadas al tenant. */
public interface ShipmentJpaRepository extends JpaRepository<Shipment, UUID> {

    Optional<Shipment> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Shipment> findByTenantIdAndOrderIdOrderByCreatedAtAsc(UUID tenantId, UUID orderId);

    List<Shipment> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    boolean existsByTenantIdAndOrderIdAndShippedAtIsNotNull(UUID tenantId, UUID orderId);
}

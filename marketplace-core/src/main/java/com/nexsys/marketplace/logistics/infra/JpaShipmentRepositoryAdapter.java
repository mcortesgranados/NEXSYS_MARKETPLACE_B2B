package com.nexsys.marketplace.logistics.infra;

import com.nexsys.marketplace.logistics.domain.Shipment;
import com.nexsys.marketplace.logistics.domain.ShipmentRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaShipmentRepositoryAdapter implements ShipmentRepository {

    private final ShipmentJpaRepository jpa;

    public JpaShipmentRepositoryAdapter(ShipmentJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Shipment> findById(UUID id) {
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public Shipment save(Shipment shipment) {
        return jpa.save(shipment);
    }

    @Override
    public Shipment saveAndFlush(Shipment shipment) {
        return jpa.saveAndFlush(shipment);
    }

    @Override
    public List<Shipment> findByOrderId(UUID orderId) {
        return jpa.findByTenantIdAndOrderIdOrderByCreatedAtAsc(TenantContextHolder.require(), orderId);
    }

    @Override
    public List<Shipment> findByTenantIdOrderByCreatedAtDesc(UUID tenantId) {
        return jpa.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    @Override
    public boolean existsDispatchedByOrderId(UUID orderId) {
        return jpa.existsByTenantIdAndOrderIdAndShippedAtIsNotNull(TenantContextHolder.require(), orderId);
    }
}

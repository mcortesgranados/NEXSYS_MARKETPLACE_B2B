package com.nexsys.marketplace.logistics.infra;

import com.nexsys.marketplace.logistics.domain.Rma;
import com.nexsys.marketplace.logistics.domain.RmaRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaRmaRepositoryAdapter implements RmaRepository {

    private final RmaJpaRepository jpa;

    public JpaRmaRepositoryAdapter(RmaJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Rma> findById(UUID id) {
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public Rma save(Rma rma) {
        return jpa.save(rma);
    }

    @Override
    public List<Rma> findByOrderId(UUID orderId) {
        return jpa.findByTenantIdAndOrderIdOrderByCreatedAtAsc(TenantContextHolder.require(), orderId);
    }

    @Override
    public List<Rma> findByTenantIdOrderByCreatedAtDesc(UUID tenantId) {
        return jpa.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }
}

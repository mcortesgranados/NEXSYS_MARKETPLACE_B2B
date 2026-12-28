package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaSalesOrderRepositoryAdapter implements SalesOrderRepository {

    private final SalesOrderJpaRepository jpa;

    public JpaSalesOrderRepositoryAdapter(SalesOrderJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<SalesOrder> findById(UUID id) {
        // WF-13: el id solo se resuelve dentro del tenant del contexto (defensa en profundidad ademas de RLS).
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public SalesOrder save(SalesOrder order) {
        return jpa.save(order);
    }

    @Override
    public SalesOrder saveAndFlush(SalesOrder order) {
        return jpa.saveAndFlush(order);
    }

    @Override
    public Optional<SalesOrder> findByQuoteVersionId(UUID quoteVersionId) {
        return jpa.findByTenantIdAndQuoteVersionId(TenantContextHolder.require(), quoteVersionId);
    }

    @Override
    public Optional<SalesOrder> findByLineId(UUID orderLineId) {
        return jpa.findByTenantIdAndLineId(TenantContextHolder.require(), orderLineId);
    }

    @Override
    public java.util.List<SalesOrder> findByTenantIdOrderByCreatedAtDesc(UUID tenantId) {
        return jpa.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }
}

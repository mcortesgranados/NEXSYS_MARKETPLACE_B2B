package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Supplier;
import com.nexsys.marketplace.network.domain.SupplierRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link SupplierRepository} (WF-06); filtra por el tenant del contexto ademas de la RLS. */
@Repository
public class JpaSupplierRepositoryAdapter implements SupplierRepository {

    private final SupplierJpaRepository jpa;

    public JpaSupplierRepositoryAdapter(SupplierJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Supplier save(Supplier supplier) {
        return jpa.saveAndFlush(supplier);
    }

    @Override
    public Optional<Supplier> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<Supplier> findAll(UUID tenantId) {
        return jpa.findByTenantIdOrderByCodeAsc(tenantId);
    }

    @Override
    public boolean existsByCode(UUID tenantId, String code) {
        return jpa.existsByTenantIdAndCode(tenantId, code);
    }
}


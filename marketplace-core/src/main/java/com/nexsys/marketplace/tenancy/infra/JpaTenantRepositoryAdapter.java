package com.nexsys.marketplace.tenancy.infra;

import com.nexsys.marketplace.tenancy.domain.Tenant;
import com.nexsys.marketplace.tenancy.domain.TenantRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador: implementa el puerto de dominio con Spring Data. */
@Repository
public class JpaTenantRepositoryAdapter implements TenantRepository {

    private final TenantJpaRepository jpa;

    public JpaTenantRepositoryAdapter(TenantJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Tenant> findById(UUID id) {
        return jpa.findById(id);
    }

    @Override
    public boolean existsByCode(String code) {
        return jpa.existsByCode(code);
    }

    @Override
    public Tenant save(Tenant tenant) {
        return jpa.save(tenant);
    }
}

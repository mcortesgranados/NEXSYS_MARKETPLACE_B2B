package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Sku;
import com.nexsys.marketplace.catalog.domain.SkuRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link SkuRepository} (WF-10). */
@Repository
public class JpaSkuRepositoryAdapter implements SkuRepository {

    private final SkuJpaRepository jpa;

    public JpaSkuRepositoryAdapter(SkuJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Sku> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }
}

package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Catalog;
import com.nexsys.marketplace.catalog.domain.CatalogRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link CatalogRepository} (WF-09). */
@Repository
public class JpaCatalogRepositoryAdapter implements CatalogRepository {

    private final CatalogJpaRepository jpa;

    public JpaCatalogRepositoryAdapter(CatalogJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Catalog save(Catalog catalog) {
        return jpa.saveAndFlush(catalog);
    }

    @Override
    public Optional<Catalog> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<Catalog> findAll(UUID tenantId) {
        return jpa.findByTenantIdOrderByNameAsc(tenantId);
    }

    @Override
    public boolean existsByName(UUID tenantId, String name) {
        return jpa.existsByTenantIdAndName(tenantId, name);
    }
}

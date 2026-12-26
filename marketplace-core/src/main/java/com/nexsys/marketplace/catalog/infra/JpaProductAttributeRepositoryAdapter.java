package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.ProductAttribute;
import com.nexsys.marketplace.catalog.domain.ProductAttributeRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link ProductAttributeRepository} (WF-09). */
@Repository
public class JpaProductAttributeRepositoryAdapter implements ProductAttributeRepository {

    private final ProductAttributeJpaRepository jpa;

    public JpaProductAttributeRepositoryAdapter(ProductAttributeJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ProductAttribute save(ProductAttribute attribute) {
        return jpa.saveAndFlush(attribute);
    }

    @Override
    public Optional<ProductAttribute> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<ProductAttribute> findByCatalog(UUID tenantId, UUID catalogId) {
        return jpa.findByTenantIdAndCatalogIdOrderByCodeAsc(tenantId, catalogId);
    }

    @Override
    public List<ProductAttribute> findAll(UUID tenantId) {
        return jpa.findByTenantIdOrderByCodeAsc(tenantId);
    }

    @Override
    public boolean existsByCode(UUID tenantId, UUID catalogId, String code) {
        return jpa.existsByTenantIdAndCatalogIdAndCode(tenantId, catalogId, code);
    }

    @Override
    public Optional<ProductAttribute> findByCode(UUID tenantId, UUID catalogId, String code) {
        return jpa.findByTenantIdAndCatalogIdAndCode(tenantId, catalogId, code);
    }
}

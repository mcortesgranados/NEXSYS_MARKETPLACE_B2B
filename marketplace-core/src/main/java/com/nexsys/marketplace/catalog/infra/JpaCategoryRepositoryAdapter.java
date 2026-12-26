package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Category;
import com.nexsys.marketplace.catalog.domain.CategoryRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link CategoryRepository} (WF-09). */
@Repository
public class JpaCategoryRepositoryAdapter implements CategoryRepository {

    private final CategoryJpaRepository jpa;

    public JpaCategoryRepositoryAdapter(CategoryJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Category save(Category category) {
        return jpa.saveAndFlush(category);
    }

    @Override
    public Optional<Category> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<Category> findByCatalog(UUID tenantId, UUID catalogId) {
        return jpa.findByTenantIdAndCatalogIdOrderByPathAsc(tenantId, catalogId);
    }

    @Override
    public boolean existsByPath(UUID tenantId, UUID catalogId, String path) {
        return jpa.existsByTenantIdAndCatalogIdAndPath(tenantId, catalogId, path);
    }

    @Override
    public int repathSubtree(UUID tenantId, UUID catalogId, String oldPath, String newPath) {
        return jpa.repathDescendants(tenantId, catalogId, oldPath, newPath, oldPath.length());
    }
}

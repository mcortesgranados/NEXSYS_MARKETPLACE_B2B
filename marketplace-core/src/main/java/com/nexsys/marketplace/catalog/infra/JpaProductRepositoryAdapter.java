package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Product;
import com.nexsys.marketplace.catalog.domain.ProductRepository;
import com.nexsys.marketplace.catalog.domain.ProductStatus;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaProductRepositoryAdapter implements ProductRepository {

    private final ProductJpaRepository jpa;

    public JpaProductRepositoryAdapter(ProductJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Product> findById(UUID id) {
        return jpa.findById(id);
    }

    @Override
    public Product save(Product product) {
        return jpa.saveAndFlush(product);
    }

    @Override
    public List<Product> findByTenantIdOrderByName(UUID tenantId) {
        return jpa.findByTenantIdOrderByNameAsc(tenantId);
    }

    @Override
    public long countPublishedByCategory(UUID tenantId, UUID categoryId) {
        return jpa.countByTenantIdAndCategoryIdAndStatus(tenantId, categoryId, ProductStatus.PUBLISHED);
    }

    @Override
    public Optional<Product> findBySkuId(UUID tenantId, UUID skuId) {
        return jpa.findByTenantIdAndSkuId(tenantId, skuId);
    }

    @Override
    public List<Product> search(UUID tenantId, UUID manufacturerId, UUID categoryId, ProductStatus status) {
        return jpa.search(tenantId, manufacturerId, categoryId, status);
    }
}

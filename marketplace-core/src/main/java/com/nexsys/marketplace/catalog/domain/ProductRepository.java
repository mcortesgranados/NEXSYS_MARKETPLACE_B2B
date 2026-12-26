package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link Product}; el adaptador JPA vive en {@code catalog.infra}. */
public interface ProductRepository {

    Optional<Product> findById(UUID id);

    Product save(Product product);

    List<Product> findByTenantIdOrderByName(UUID tenantId);

    /** Productos en estado {@code PUBLISHED} de una categoria del tenant (WF-09: bloquea desactivarla). */
    long countPublishedByCategory(UUID tenantId, UUID categoryId);
}

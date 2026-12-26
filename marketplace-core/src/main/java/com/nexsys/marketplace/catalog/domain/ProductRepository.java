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

    /** Producto dueno de un SKU (WF-10: activar, archivar o editar un SKU pasa por su producto). */
    Optional<Product> findBySkuId(UUID tenantId, UUID skuId);

    /** Listado filtrable por fabricante, categoria y estado (WF-10); los filtros nulos no restringen. */
    List<Product> search(UUID tenantId, UUID manufacturerId, UUID categoryId, ProductStatus status);
}

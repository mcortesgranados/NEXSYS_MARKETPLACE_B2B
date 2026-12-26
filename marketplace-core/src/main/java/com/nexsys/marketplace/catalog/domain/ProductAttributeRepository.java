package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link ProductAttribute} (WF-09); el adaptador JPA vive en {@code catalog.infra}. */
public interface ProductAttributeRepository {

    ProductAttribute save(ProductAttribute attribute);

    Optional<ProductAttribute> findById(UUID tenantId, UUID id);

    List<ProductAttribute> findByCatalog(UUID tenantId, UUID catalogId);

    List<ProductAttribute> findAll(UUID tenantId);

    boolean existsByCode(UUID tenantId, UUID catalogId, String code);

    /** Atributo por su codigo dentro de un catalogo (WF-10: resuelve los atributos de un SKU). */
    Optional<ProductAttribute> findByCode(UUID tenantId, UUID catalogId, String code);
}

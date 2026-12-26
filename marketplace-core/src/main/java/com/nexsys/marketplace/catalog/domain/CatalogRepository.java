package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Catalog} (WF-09); el adaptador JPA vive en {@code catalog.infra}. */
public interface CatalogRepository {

    Catalog save(Catalog catalog);

    Optional<Catalog> findById(UUID tenantId, UUID id);

    List<Catalog> findAll(UUID tenantId);

    boolean existsByName(UUID tenantId, String name);
}

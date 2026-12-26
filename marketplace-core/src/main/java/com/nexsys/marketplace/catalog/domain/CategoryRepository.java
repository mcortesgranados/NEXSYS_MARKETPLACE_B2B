package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Category} (WF-09); el adaptador JPA vive en {@code catalog.infra}. */
public interface CategoryRepository {

    Category save(Category category);

    Optional<Category> findById(UUID tenantId, UUID id);

    List<Category> findByCatalog(UUID tenantId, UUID catalogId);

    boolean existsByPath(UUID tenantId, UUID catalogId, String path);

    /**
     * Reescribe el {@code path} de los descendientes estrictos del nodo movido (los que empiezan por
     * {@code oldPath + "/"}) sustituyendo ese prefijo por {@code newPath}. El nodo movido lo guarda el
     * servicio con {@link #save(Category)}. Devuelve cuantas filas cambio.
     */
    int repathSubtree(UUID tenantId, UUID catalogId, String oldPath, String newPath);
}

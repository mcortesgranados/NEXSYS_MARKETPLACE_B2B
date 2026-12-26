package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface CategoryJpaRepository extends JpaRepository<Category, UUID> {

    Optional<Category> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Category> findByTenantIdAndCatalogIdOrderByPathAsc(UUID tenantId, UUID catalogId);

    boolean existsByTenantIdAndCatalogIdAndPath(UUID tenantId, UUID catalogId, String path);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Category c
               set c.path = concat(:newPath, substring(c.path, :oldLength + 1))
             where c.tenantId = :tenantId
               and c.catalogId = :catalogId
               and c.path like concat(:oldPath, '/%')
            """)
    int repathDescendants(@Param("tenantId") UUID tenantId, @Param("catalogId") UUID catalogId,
                          @Param("oldPath") String oldPath, @Param("newPath") String newPath,
                          @Param("oldLength") int oldLength);
}

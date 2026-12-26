package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Product;
import com.nexsys.marketplace.catalog.domain.ProductStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link Product}. */
public interface ProductJpaRepository extends JpaRepository<Product, UUID> {

    List<Product> findByTenantIdOrderByNameAsc(UUID tenantId);

    long countByTenantIdAndCategoryIdAndStatus(UUID tenantId, UUID categoryId, ProductStatus status);

    @Query("select distinct p from Product p join p.skus s where p.tenantId = :tenantId and s.id = :skuId")
    Optional<Product> findByTenantIdAndSkuId(@Param("tenantId") UUID tenantId, @Param("skuId") UUID skuId);

    @Query("""
            select p from Product p
             where p.tenantId = :tenantId
               and (:manufacturerId is null or p.manufacturerId = :manufacturerId)
               and (:categoryId is null or p.categoryId = :categoryId)
               and (:status is null or p.status = :status)
             order by p.name asc
            """)
    List<Product> search(@Param("tenantId") UUID tenantId,
                         @Param("manufacturerId") UUID manufacturerId,
                         @Param("categoryId") UUID categoryId,
                         @Param("status") ProductStatus status);
}

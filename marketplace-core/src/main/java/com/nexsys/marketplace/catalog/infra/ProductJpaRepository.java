package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link Product}. */
public interface ProductJpaRepository extends JpaRepository<Product, UUID> {

    List<Product> findByTenantIdOrderByNameAsc(UUID tenantId);
}

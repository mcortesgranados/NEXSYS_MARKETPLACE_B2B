package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.PriceList;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link PriceList}. */
public interface PriceListJpaRepository extends JpaRepository<PriceList, UUID> {

    List<PriceList> findByTenantIdOrderByNameAsc(UUID tenantId);
}

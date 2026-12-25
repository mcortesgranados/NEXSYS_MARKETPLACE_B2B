package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Partner;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link Partner}. */
public interface PartnerJpaRepository extends JpaRepository<Partner, UUID> {

    List<Partner> findByTenantIdOrderByLegalNameAsc(UUID tenantId);

    Optional<Partner> findByTenantIdAndCode(UUID tenantId, String code);

    boolean existsByTenantIdAndCode(UUID tenantId, String code);
}

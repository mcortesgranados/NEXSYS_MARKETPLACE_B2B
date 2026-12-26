package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.EndCustomer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface EndCustomerJpaRepository extends JpaRepository<EndCustomer, UUID> {

    Optional<EndCustomer> findByTenantIdAndId(UUID tenantId, UUID id);

    List<EndCustomer> findByTenantIdOrderByLegalNameAsc(UUID tenantId);

    List<EndCustomer> findByTenantIdAndResellerIdOrderByLegalNameAsc(UUID tenantId, UUID resellerId);

    boolean existsByTenantIdAndResellerIdAndTaxId(UUID tenantId, UUID resellerId, String taxId);
}


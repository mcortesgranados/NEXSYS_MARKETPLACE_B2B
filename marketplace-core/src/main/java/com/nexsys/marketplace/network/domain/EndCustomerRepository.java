package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de clientes finales (WF-07). */
public interface EndCustomerRepository {

    EndCustomer save(EndCustomer endCustomer);

    Optional<EndCustomer> findById(UUID tenantId, UUID id);

    List<EndCustomer> findAll(UUID tenantId);

    List<EndCustomer> findByResellerId(UUID tenantId, UUID resellerId);

    boolean existsByResellerAndTaxId(UUID tenantId, UUID resellerId, String taxId);
}


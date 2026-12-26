package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de proveedores (WF-06). */
public interface SupplierRepository {

    Supplier save(Supplier supplier);

    Optional<Supplier> findById(UUID tenantId, UUID id);

    List<Supplier> findAll(UUID tenantId);

    boolean existsByCode(UUID tenantId, String code);
}

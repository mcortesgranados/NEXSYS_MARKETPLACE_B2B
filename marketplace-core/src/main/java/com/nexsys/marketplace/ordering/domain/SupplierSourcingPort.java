package com.nexsys.marketplace.ordering.domain;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de aprovisionamiento (WF-28): resuelve de que proveedor sale un SKU y su estado. Lo implementa
 * {@code ordering.api} sobre la fachada publica del contexto de red.
 */
public interface SupplierSourcingPort {

    /** Proveedor que ofrece el SKU: id, si esta activo, costo unitario y moneda del producto. */
    record Source(UUID supplierId, boolean active, BigDecimal unitCost, String currency) {
    }

    /** Proveedor del SKU en el tenant; vacio si ningun proveedor activo lo ofrece. */
    Optional<Source> sourceForSku(UUID tenantId, UUID skuId);

    /** Estado del proveedor ({@code ACTIVE}/{@code INACTIVE}); vacio si no existe en el tenant. */
    Optional<String> supplierStatus(UUID tenantId, UUID supplierId);
}

package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de productos de proveedor (WF-06). */
public interface SupplierProductRepository {

    SupplierProduct save(SupplierProduct product);

    List<SupplierProduct> findBySupplierId(UUID tenantId, UUID supplierId);

    boolean existsBySupplierSku(UUID tenantId, UUID supplierId, String supplierSku);

    /** Productos de proveedor que ofrecen un SKU del catalogo (WF-28: de ahi sale el proveedor de una linea). */
    List<SupplierProduct> findBySku(UUID tenantId, UUID skuId);
}

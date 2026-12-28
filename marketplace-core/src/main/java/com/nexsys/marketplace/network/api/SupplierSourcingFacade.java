package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.domain.Supplier;
import com.nexsys.marketplace.network.domain.SupplierProduct;
import com.nexsys.marketplace.network.domain.SupplierProductRepository;
import com.nexsys.marketplace.network.domain.SupplierRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Fachada del contexto de red para Ordering (PKG-02): resuelve el proveedor de un SKU a partir de
 * {@code supplier_product} (el de menor costo entre los activos) y dice si esta activo, para que
 * {@code ordering.app.PurchaseOrderService} emita las ordenes de compra por proveedor (WF-28).
 */
@Component
public class SupplierSourcingFacade {

    private final SupplierProductRepository supplierProducts;
    private final SupplierRepository suppliers;

    public SupplierSourcingFacade(SupplierProductRepository supplierProducts, SupplierRepository suppliers) {
        this.supplierProducts = supplierProducts;
        this.suppliers = suppliers;
    }

    /** Proveedor que ofrece el SKU: id, si esta activo, costo unitario y moneda del producto. */
    public record Source(UUID supplierId, boolean active, BigDecimal unitCost, String currency) {
    }

    /** Proveedor del SKU en el tenant del contexto; vacio si ningun proveedor activo lo ofrece. */
    public Optional<Source> sourceForSku(UUID tenantId, UUID skuId) {
        for (SupplierProduct product : supplierProducts.findBySku(tenantId, skuId)) {
            Optional<Supplier> supplier = suppliers.findById(tenantId, product.getSupplierId());
            if (supplier.isPresent()) {
                return Optional.of(new Source(supplier.get().getId(), supplier.get().isActive(),
                        product.getUnitCost(), product.getCurrency()));
            }
        }
        return Optional.empty();
    }

    /** Proveedor por id, para leer su estado (activo/inactivo) al emitir una PO. */
    public Optional<String> supplierStatus(UUID tenantId, UUID supplierId) {
        return suppliers.findById(tenantId, supplierId).map(supplier -> supplier.getStatus().name());
    }
}

package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.Supplier;
import com.nexsys.marketplace.network.domain.SupplierProduct;

import java.util.List;
import java.util.UUID;

/**
 * Proyeccion que consume el reseller (WF-06): identidad del proveedor y catalogo SIN costo. No tiene
 * {@code unitCost}, {@code supplierSku} ni {@code leadTimeDays}; el test de contrato JSON del paquete
 * verifica que esas claves no aparecen en la respuesta.
 */
public record SupplierPublicView(UUID id, String code, String legalName, String status, String country,
                                 List<PublicProduct> products) {

    /** Producto tal como lo ve el reseller: nombre y estado, sin datos de costo ni de aprovisionamiento. */
    public record PublicProduct(UUID id, String name, String status) {

        static PublicProduct from(SupplierProduct product) {
            return new PublicProduct(product.getId(), product.getName(), product.getStatus().name());
        }
    }

    public static SupplierPublicView from(Supplier supplier, List<SupplierProduct> products) {
        return new SupplierPublicView(supplier.getId(), supplier.getCode(), supplier.getLegalName(),
                supplier.getStatus().name(), supplier.getCountry(),
                products.stream().map(PublicProduct::from).toList());
    }
}


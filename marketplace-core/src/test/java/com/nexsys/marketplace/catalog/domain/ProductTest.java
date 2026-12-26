package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductTest {

    @Test
    void noSePublicaSinSkuActivo() {
        Product product = Product.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                ProductType.HARDWARE,
                "Laptop empresarial 14",
                "Laptop para corporativo"
        );

        assertThrows(DomainException.class, product::publish);
    }

    @Test
    void sePublicaConSkuActivo() {
        Product product = Product.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                ProductType.HARDWARE,
                "Laptop empresarial 14",
                "Laptop para corporativo"
        );
        Sku sku = Sku.create("lap-14-16-512", "Laptop 14 16GB 512GB SSD", null);

        product.addSku(sku);
        product.publish();

        assertEquals(ProductStatus.PUBLISHED, product.getStatus());
        assertEquals(1, product.getSkus().size());
        assertEquals("LAP-14-16-512", product.getSkus().get(0).getSkuCode());
    }

    @Test
    void rechazaSkuDuplicadoEnElMismoProducto() {
        Product product = Product.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                ProductType.HARDWARE,
                "Laptop empresarial 14",
                null
        );

        product.addSku(Sku.create("lap-14-16-512", "Laptop 16GB", null));

        assertThrows(DomainException.class, () ->
                product.addSku(Sku.create("lap-14-16-512", "Laptop duplicada", null))
        );
    }
}

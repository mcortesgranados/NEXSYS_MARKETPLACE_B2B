package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-10: invariantes de {@link Product} con {@link Sku}, {@link Bundle}/{@link BundleGraph},
 * {@link ProductDocument}, {@link ProductEquivalence} y {@link AttributeValueNormalizer}. Cubre los
 * criterios: {@code publish()} sin SKU activo es {@code 409 PRODUCT_WITHOUT_ACTIVE_SKU}, bundle que se
 * contiene directa o transitivamente es {@code 422 BUNDLE_CYCLE}, {@code termMonths} nulo en SKU
 * {@code SUBSCRIPTION}/{@code TRIAL} o de producto {@code CLOUD} es {@code 422}, y un producto publicado
 * no puede quedarse sin SKU activo.
 */
class ProductSkuTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID CATALOG = UUID.randomUUID();
    private static final UUID MANUFACTURER = UUID.randomUUID();

    private static Product product(ProductType type) {
        return Product.create(TENANT, CATALOG, MANUFACTURER, null, type, "Laptop 14", null);
    }

    @Test
    void publicar_sin_sku_activo_es_product_without_active_sku_y_publicar_marca_published_at() {
        Product laptop = product(ProductType.HARDWARE);
        assertThatThrownBy(laptop::publish)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.PRODUCT_WITHOUT_ACTIVE_SKU);
        assertThat(laptop.getStatus()).isEqualTo(ProductStatus.DRAFT);

        Sku sku = Sku.create("lap-14-16-512", "Laptop 14 16GB 512GB", null);
        laptop.addSku(sku);
        laptop.publish();
        assertThat(laptop.getStatus()).isEqualTo(ProductStatus.PUBLISHED);
        assertThat(laptop.getPublishedAt()).isNotNull();
        assertThat(laptop.getUpdatedAt()).isAfterOrEqualTo(laptop.getCreatedAt());

        assertThatThrownBy(laptop::publish)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void un_sku_de_suscripcion_o_de_producto_cloud_exige_term_months() {
        assertThatThrownBy(() -> Sku.create("cld-001", "Suscripcion mensual", null, null, LicenseType.SUBSCRIPTION,
                null, null))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.SUBSCRIPTION_TERM_REQUIRED);
        assertThatThrownBy(() -> Sku.create("cld-002", "Prueba", null, null, LicenseType.TRIAL, null, null))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.SUBSCRIPTION_TERM_REQUIRED);

        Sku annual = Sku.create("cld-003", "Suscripcion anual", "SEAT", "DIGITAL", LicenseType.SUBSCRIPTION, 12, null);
        assertThat(annual.getLicenseType()).isEqualTo(LicenseType.SUBSCRIPTION);
        assertThat(annual.getTermMonths()).isEqualTo(12);
        assertThat(annual.getUom()).isEqualTo("SEAT");
        assertThat(annual.getTaxCategory()).isEqualTo("DIGITAL");

        // Producto CLOUD: aunque la licencia no diga nada, el plazo es obligatorio.
        Product cloud = product(ProductType.CLOUD);
        assertThatThrownBy(() -> cloud.addSku(Sku.create("cld-004", "Sin plazo", null)))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.SUBSCRIPTION_TERM_REQUIRED);
        cloud.addSku(Sku.create("cld-005", "Con plazo", null, null, null, 24, null));
        assertThat(cloud.getSkus()).hasSize(1);
    }

    @Test
    void un_producto_publicado_no_puede_quedar_sin_sku_activo() {
        Product laptop = product(ProductType.HARDWARE);
        laptop.addSku(Sku.create("lap-a", "Laptop A", null));
        laptop.addSku(Sku.create("lap-b", "Laptop B", null));
        laptop.publish();
        UUID a = laptop.getSkus().get(0).getId();
        UUID b = laptop.getSkus().get(1).getId();

        laptop.archiveSku(a);
        assertThat(laptop.requireSku(a).getStatus()).isEqualTo(SkuStatus.ARCHIVED);
        assertThatThrownBy(() -> laptop.archiveSku(b))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThat(laptop.requireSku(b).getStatus()).isEqualTo(SkuStatus.ACTIVE);
    }

    @Test
    void transiciones_de_sku_y_edicion() {
        Product laptop = product(ProductType.HARDWARE);
        Sku sku = Sku.create("lap-c", "Laptop C", null);
        laptop.addSku(sku);
        UUID skuId = sku.getId();

        // Ya activo: activar otra vez es 409.
        assertThatThrownBy(() -> laptop.activateSku(skuId))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        sku.deactivate();
        assertThat(sku.getStatus()).isEqualTo(SkuStatus.INACTIVE);
        laptop.activateSku(skuId);
        assertThat(sku.getStatus()).isEqualTo(SkuStatus.ACTIVE);

        // Un SKU archivado no vuelve ni se edita.
        laptop.archiveSku(skuId);
        assertThat(sku.getStatus()).isEqualTo(SkuStatus.ARCHIVED);
        assertThatThrownBy(() -> laptop.activateSku(skuId))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThatThrownBy(() -> laptop.archiveSku(skuId))
                .isInstanceOf(DomainException.class);

        // Editar cambia los datos y valida la licencia.
        Product otro = product(ProductType.HARDWARE);
        Sku editable = Sku.create("lap-d", "Laptop D", null);
        otro.addSku(editable);
        otro.updateSku(editable.getId(), "Laptop D v2", "unit", "standard", LicenseType.PERPETUAL, null,
                "{\"ram_gb\":16}");
        assertThat(editable.getName()).isEqualTo("Laptop D v2");
        assertThat(editable.getUom()).isEqualTo("UNIT");
        assertThat(editable.getTaxCategory()).isEqualTo("STANDARD");
        assertThat(editable.getAttributes()).isEqualTo("{\"ram_gb\":16}");
        assertThatThrownBy(() -> otro.updateSku(editable.getId(), "Laptop D", null, null, LicenseType.SUBSCRIPTION,
                null, null))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.SUBSCRIPTION_TERM_REQUIRED);

        assertThatThrownBy(() -> otro.requireSku(UUID.randomUUID()))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void un_bundle_no_se_contiene_a_si_mismo_ni_en_ciclo() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();
        UUID skuP1 = UUID.randomUUID();
        UUID skuP2 = UUID.randomUUID();
        UUID skuP3 = UUID.randomUUID();

        // Directo: bundle de P1 con un SKU de P1.
        Bundle bundleP1 = Bundle.create(TENANT, p1, "Kit P1");
        assertThatThrownBy(() -> bundleP1.addItem(skuP1, p1, 1))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.BUNDLE_CYCLE);

        // Transitivo: P1 contiene SKU de P2 y P2 contiene SKU de P3 (P1 alcanza a P3); anadir un SKU de P1
        // al bundle de P3 cerraria el ciclo, mientras que anadir un SKU de P3 al bundle de P1 no lo cierra.
        BundleGraph graph = BundleGraph.of(List.of(new BundleEdge(p1, p2), new BundleEdge(p2, p3)));
        assertThat(graph.reaches(p3, p1)).isFalse();
        assertThat(graph.reaches(p1, p3)).isTrue();
        graph.assertCanContain(p1, p3); // permitido: P3 no alcanza a P1
        assertThatThrownBy(() -> graph.assertCanContain(p3, p1))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.BUNDLE_CYCLE);
        assertThatThrownBy(() -> graph.assertCanContain(p3, p2))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.BUNDLE_CYCLE);
        assertThatThrownBy(() -> graph.assertCanContain(p2, p2))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.BUNDLE_CYCLE);

        // Aristas: agregar un SKU de otro producto y rechazar el duplicado y la cantidad no positiva.
        BundleItem item = bundleP1.addItem(skuP2, p2, 2);
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(bundleP1.getItems()).hasSize(1);
        assertThatThrownBy(() -> bundleP1.addItem(skuP2, p2, 1))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.CONFLICT);
        assertThatThrownBy(() -> bundleP1.addItem(skuP3, p3, 0))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(BundleGraph.empty().reaches(p1, p2)).isFalse();
    }

    @Test
    void documentos_equivalencias_y_normalizacion_de_atributos() {
        ProductDocument doc = ProductDocument.create(TENANT, UUID.randomUUID(), ProductDocumentType.DATASHEET,
                "https://docs.example.test/laptop.pdf", "1.0", LocalDate.of(2026, 1, 1));
        assertThat(doc.getUrl()).isEqualTo("https://docs.example.test/laptop.pdf");
        assertThat(doc.getVersion()).isEqualTo("1.0");
        assertThatThrownBy(() -> ProductDocument.create(TENANT, UUID.randomUUID(), ProductDocumentType.MANUAL,
                "ftp://docs.example.test/manual.pdf", null, null))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);

        UUID sku = UUID.randomUUID();
        ProductEquivalence equivalence = ProductEquivalence.create(TENANT, sku, UUID.randomUUID(),
                EquivalenceType.UPGRADE);
        assertThat(equivalence.getType()).isEqualTo(EquivalenceType.UPGRADE);
        assertThatThrownBy(() -> ProductEquivalence.create(TENANT, sku, sku, EquivalenceType.ALTERNATIVE))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);

        assertThat(AttributeValueNormalizer.normalize(AttributeType.NUMBER, " 16.0 ")).isEqualTo("16");
        assertThat(AttributeValueNormalizer.normalize(AttributeType.NUMBER, "512.50")).isEqualTo("512.5");
        assertThat(AttributeValueNormalizer.normalize(AttributeType.BOOLEAN, "TRUE")).isEqualTo("true");
        assertThat(AttributeValueNormalizer.normalize(AttributeType.TEXT, "  Laptop   Pro 15  ")).isEqualTo("laptop pro 15");
        assertThat(AttributeValueNormalizer.normalize(AttributeType.ENUM, "Convertible")).isEqualTo("convertible");
        assertThatThrownBy(() -> AttributeValueNormalizer.normalize(AttributeType.NUMBER, "dieciseis"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> AttributeValueNormalizer.normalize(AttributeType.BOOLEAN, "si"))
                .isInstanceOf(DomainException.class);
    }
}

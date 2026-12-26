package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-09: invariantes de {@link Catalog}, {@link Category} y {@link ProductAttribute}. Cubre el path
 * materializado, la prohibicion de ciclos ({@code 422 CATEGORY_CYCLE}), el recalculo al mover y la regla
 * de que una categoria {@code INACTIVE} no admite productos publicados ni subcategorias nuevas.
 */
class CatalogTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID CATALOG = UUID.randomUUID();
    private static final UUID OTHER_CATALOG = UUID.randomUUID();

    @Test
    void el_path_sale_del_slug_del_nombre_y_del_padre() {
        Category root = Category.create(TENANT, CATALOG, null, "  Portátiles  ");
        assertThat(root.getPath()).isEqualTo("portatiles");
        assertThat(root.getName()).isEqualTo("Portátiles");
        assertThat(root.getParentId()).isNull();
        assertThat(root.getStatus()).isEqualTo(CategoryStatus.ACTIVE);

        Category child = Category.create(TENANT, CATALOG, root, "Laptops Pro");
        assertThat(child.getPath()).isEqualTo("portatiles/laptops-pro");
        assertThat(child.getParentId()).isEqualTo(root.getId());

        Category grandChild = Category.create(TENANT, CATALOG, child, "Impresoras & Escáneres");
        assertThat(grandChild.getPath()).isEqualTo("portatiles/laptops-pro/impresoras-escaneres");

        assertThat(Category.slug("  Redes / Switching ")).isEqualTo("redes-switching");
        assertThatThrownBy(() -> Category.slug("!!!"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> Category.create(TENANT, CATALOG, null, "   "))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void la_hija_no_cruza_de_catalogo_y_el_padre_inactivo_no_admite_hijas() {
        Category root = Category.create(TENANT, CATALOG, null, "Portátiles");
        assertThatThrownBy(() -> Category.create(TENANT, OTHER_CATALOG, root, "Hija"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);

        root.deactivate();
        assertThat(root.acceptsPublishedProducts()).isFalse();
        assertThatThrownBy(() -> Category.create(TENANT, CATALOG, root, "Hija"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void mover_a_si_misma_o_a_un_descendiente_es_category_cycle_y_mover_recalcula_el_path() {
        Category a = Category.create(TENANT, CATALOG, null, "Portátiles");
        Category b = Category.create(TENANT, CATALOG, a, "Laptops");
        Category c = Category.create(TENANT, CATALOG, b, "Pro");
        assertThat(c.getPath()).isEqualTo("portatiles/laptops/pro");

        assertThatThrownBy(() -> a.moveTo(a))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.CATEGORY_CYCLE);
        assertThatThrownBy(() -> a.moveTo(c))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.CATEGORY_CYCLE);
        assertThatThrownBy(() -> b.moveTo(c))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.CATEGORY_CYCLE);
        assertThat(a.getPath()).isEqualTo("portatiles");

        // Mover a otra rama devuelve el path anterior y deja el nuevo.
        Category s = Category.create(TENANT, CATALOG, null, "Servidores");
        String previous = b.moveTo(s);
        assertThat(previous).isEqualTo("portatiles/laptops");
        assertThat(b.getPath()).isEqualTo("servidores/laptops");
        assertThat(b.getParentId()).isEqualTo(s.getId());

        // A la raiz: el path es solo el segmento; repetirlo no cambia nada (devuelve null).
        String previous2 = c.moveTo(null);
        assertThat(previous2).isEqualTo("portatiles/laptops/pro");
        assertThat(c.getPath()).isEqualTo("pro");
        assertThat(c.getParentId()).isNull();
        assertThat(c.moveTo(null)).isNull();

        // Un destino de otro catalogo es 400.
        Category foreign = Category.create(TENANT, OTHER_CATALOG, null, "Ajeno");
        assertThatThrownBy(() -> a.moveTo(foreign))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void desactivar_y_reactivar_respetan_el_estado() {
        Category root = Category.create(TENANT, CATALOG, null, "Portátiles");
        assertThat(root.acceptsPublishedProducts()).isTrue();

        root.deactivate();
        assertThat(root.getStatus()).isEqualTo(CategoryStatus.INACTIVE);
        assertThat(root.acceptsPublishedProducts()).isFalse();
        assertThatThrownBy(root::deactivate)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        root.activate();
        assertThat(root.getStatus()).isEqualTo(CategoryStatus.ACTIVE);
        assertThat(root.acceptsPublishedProducts()).isTrue();
        assertThatThrownBy(root::activate)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void el_catalogo_valida_nombre_moneda_y_locale() {
        Catalog catalog = Catalog.create(TENANT, " Catálogo Corporativo ", "cop", null);
        assertThat(catalog.getName()).isEqualTo("Catálogo Corporativo");
        assertThat(catalog.getDefaultCurrency()).isEqualTo("COP");
        assertThat(catalog.getDefaultLocale()).isEqualTo("es-CO");
        assertThat(catalog.getStatus()).isEqualTo(CatalogStatus.ACTIVE);
        assertThat(catalog.isActive()).isTrue();

        assertThat(Catalog.create(TENANT, "Internacional", "USD", "en-US").getDefaultLocale()).isEqualTo("en-US");

        assertThatThrownBy(() -> Catalog.create(TENANT, "X", "PESOS", null))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> Catalog.create(TENANT, "X", "COP", "ES"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Catalog.create(TENANT, "  ", "COP", null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void el_atributo_normaliza_codigo_y_valida_unidad_y_nombre() {
        ProductAttribute attribute = ProductAttribute.define(TENANT, CATALOG, "RAM_GB", "Memoria RAM",
                AttributeType.NUMBER, "GB", true);
        assertThat(attribute.getCode()).isEqualTo("ram_gb");
        assertThat(attribute.getType()).isEqualTo(AttributeType.NUMBER);
        assertThat(attribute.getUnit()).isEqualTo("GB");
        assertThat(attribute.isFilterable()).isTrue();

        assertThat(ProductAttribute.define(TENANT, CATALOG, "color", "Color", AttributeType.TEXT, "  ", false)
                .getUnit()).isNull();

        assertThatThrownBy(() -> ProductAttribute.define(TENANT, CATALOG, "1ram", "RAM", AttributeType.NUMBER, null, false))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> ProductAttribute.define(TENANT, CATALOG, "ram_gb", " ", AttributeType.NUMBER, null, false))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> ProductAttribute.define(TENANT, CATALOG, "ram_gb", "RAM", AttributeType.NUMBER,
                "x".repeat(33), false))
                .isInstanceOf(DomainException.class);
    }
}

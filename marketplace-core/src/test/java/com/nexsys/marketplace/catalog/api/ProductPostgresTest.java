package com.nexsys.marketplace.catalog.api;

import com.nexsys.marketplace.catalog.app.AddBundleItemRequest;
import com.nexsys.marketplace.catalog.app.AddProductDocumentRequest;
import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateBundleRequest;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.DefineAttributeRequest;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.domain.AttributeType;
import com.nexsys.marketplace.catalog.domain.LicenseType;
import com.nexsys.marketplace.catalog.domain.ProductDocumentType;
import com.nexsys.marketplace.catalog.domain.ProductType;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-10 sobre PostgreSQL real: la RLS de {@code sku_attribute_value}, {@code bundle}, {@code bundle_item},
 * {@code product_document} y {@code product_equivalence} aisla a los tenants, la escritura cruzada se
 * rechaza, el indice GIN trigram existe, el listado filtra con parametros nulos y los bundles con aristas
 * entre productos se resuelven en la base real.
 */
class ProductPostgresTest extends AbstractPostgresTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private ManufacturerService manufacturerService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void rls_aisla_las_tablas_nuevas_y_rechaza_escritura_cruzada() {
        UUID a = crearTenant("PRD");
        UUID b = crearTenant("PRD");
        UUID actor = UUID.randomUUID();
        UUID productA;
        UUID skuA;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            UUID manufacturerId = manufacturerService.register(new RegisterManufacturerRequest(
                    "MFR-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Fabricante Productos",
                    "Marca", "CO", "https://example.test", null), actor).id();
            UUID catalogId = catalogService.createCatalog(new CreateCatalogRequest("Catálogo P", "COP", null), actor).id();
            catalogService.defineAttribute(new DefineAttributeRequest(catalogId, "ram_gb", "Memoria RAM",
                    AttributeType.NUMBER, "GB", true), actor);

            productA = productService.createProduct(new CreateProductRequest(catalogId, manufacturerId, null,
                    ProductType.HARDWARE, "Laptop 14", null), actor).id();
            skuA = productService.addSku(productA, new AddSkuRequest("lap-14-16", "Laptop 14 16GB", "unit", "standard",
                    null, null, Map.of("ram_gb", 16)), actor).id();
            UUID productB = productService.createProduct(new CreateProductRequest(catalogId, manufacturerId, null,
                    ProductType.HARDWARE, "Dock USB-C", null), actor).id();
            UUID skuB = productService.addSku(productB, new AddSkuRequest("dock-usb", "Dock USB-C", null, null,
                    null, null, null), actor).id();
            UUID bundleId = productService.createBundle(productA, new CreateBundleRequest("Kit Laptop"), actor).id();
            productService.addBundleItem(bundleId, new AddBundleItemRequest(skuB, 1), actor);
            productService.addDocument(productA, new AddProductDocumentRequest(ProductDocumentType.DATASHEET,
                    "https://docs.example.test/laptop14.pdf", "1.0", null), actor);
            productService.addEquivalence(skuA, new com.nexsys.marketplace.catalog.app.AddEquivalenceRequest(skuB,
                    com.nexsys.marketplace.catalog.domain.EquivalenceType.ACCESSORY), actor);

            // Listado con los tres filtros nulos: el JPQL tolera parametros nulos en PostgreSQL.
            assertThat(productService.listProducts(null, null, null)).hasSize(2);
        }

        assertThat(contar(a, "select count(*) from sku_attribute_value where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from bundle where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from bundle_item where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from product_document where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from product_equivalence where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from sku_attribute_value where tenant_id = ? and normalized_value = '16'", a))
                .isEqualTo(1);

        assertThat(contar(b, "select count(*) from sku_attribute_value where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from bundle where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from bundle_item where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from product_document where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from product_equivalence where tenant_id = ?", a)).isZero();

        // El indice GIN trigram sobre normalized_value existe (lo usa la busqueda de WF-11).
        Integer trigram = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, a.toString());
            return jdbc.queryForObject(
                    "select count(*) from pg_indexes where indexname = 'idx_sku_attribute_value_normalized_trgm'",
                    Integer.class);
        });
        assertThat(trigram).isEqualTo(1);

        // Escritura cruzada: con app.tenant_id = b no se puede insertar un documento del producto de a.
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("""
                    insert into product_document (id, tenant_id, product_id, type, url)
                    values (?, ?, ?, 'MANUAL', 'https://docs.example.test/intrusa.pdf')
                    """, UUID.randomUUID(), a, productA);
        })).isInstanceOf(DataAccessException.class);

        // Desde el tenant B los productos, SKU y equivalencias de A no existen.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(b)) {
            assertThat(productService.listProducts(null, null, null)).isEmpty();
            assertThatThrownBy(() -> productService.getProduct(productA))
                    .isInstanceOf(com.nexsys.marketplace.shared.domain.DomainException.class);
            assertThatThrownBy(() -> productService.listEquivalences(skuA))
                    .isInstanceOf(com.nexsys.marketplace.shared.domain.DomainException.class);
            assertThat(skuA).isNotNull();
        }
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private int contar(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }
}

package com.nexsys.marketplace.catalog.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.CatalogQueryService;
import com.nexsys.marketplace.catalog.app.CatalogSearchResponse;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.DefineAttributeRequest;
import com.nexsys.marketplace.catalog.app.ProductPublicationService;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.domain.AttributeType;
import com.nexsys.marketplace.catalog.domain.ProductType;
import com.nexsys.marketplace.network.app.AddContractRuleRequest;
import com.nexsys.marketplace.network.app.ContractService;
import com.nexsys.marketplace.network.app.GrantAuthorizationRequest;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.app.RevokeAuthorizationRequest;
import com.nexsys.marketplace.network.app.SignContractRequest;
import com.nexsys.marketplace.network.domain.AuthorizationType;
import com.nexsys.marketplace.network.domain.ContractRuleScope;
import com.nexsys.marketplace.network.domain.ContractRuleType;
import com.nexsys.marketplace.network.domain.ContractType;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.shared.domain.DomainException;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-11 sobre PostgreSQL real: la RLS aisla {@code product.search_text} y la busqueda solo ve el tenant en
 * contexto; la elegibilidad se recalcula en cada busqueda (revocar la autorizacion vacia el resultado) y
 * el indice GIN trigram de {@code V7_2} existe. La medicion de rendimiento con 10.000 SKU vive en
 * {@code CatalogSearchPerformancePostgresTest}.
 */
class CatalogSearchPostgresTest extends AbstractPostgresTest {

    private static final LocalDate DESDE = LocalDate.of(2020, 1, 1);
    private static final LocalDate HASTA = LocalDate.of(2099, 12, 31);

    @Autowired
    private CatalogQueryService catalogQueryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductPublicationService publicationService;

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private ManufacturerService manufacturerService;

    @Autowired
    private PartnerService partnerService;

    @Autowired
    private ContractService contractService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void rls_aisla_la_busqueda_y_rechaza_escritura_cruzada() {
        UUID a = crearTenant("BUS");
        UUID b = crearTenant("BUS");
        UUID actor = UUID.randomUUID();
        UUID partnerA;
        UUID skuA;
        UUID attrA;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            partnerA = crearPartner(actor, "CO", "ENTERPRISE");
            UUID manufacturerId = crearFabricante(actor);
            autorizarYContratar(actor, partnerA, manufacturerId);
            UUID catalogId = catalogId(actor);
            UUID categoryId = categoria(actor, catalogId);
            attrA = catalogService.defineAttribute(new DefineAttributeRequest(catalogId, "ram_gb", "Memoria RAM",
                    AttributeType.NUMBER, "GB", true), actor).id();
            UUID productId = productService.createProduct(new CreateProductRequest(catalogId, manufacturerId,
                    categoryId, ProductType.HARDWARE, "Portátil Nexsys 14", null), actor).id();
            skuA = productService.addSku(productId, new AddSkuRequest("bus-lap-14-16", "Laptop 16GB 512GB", "unit",
                    "standard", null, null, Map.of("ram_gb", 16)), actor).id();
            // Antes de publicar no aparece en la busqueda.
            assertThat(catalogQueryService.search("portatil", null, null, null, partnerA, null, null).items()).isEmpty();
            publicationService.publish(productId, actor);

            CatalogSearchResponse encontrado = catalogQueryService.search("Portátil 16 GB 512 GB", null, null,
                    null, partnerA, null, null);
            assertThat(encontrado.items()).hasSize(1);
            assertThat(encontrado.items().get(0).skuId()).isEqualTo(skuA);
            assertThat(encontrado.items().get(0).attributes()).containsEntry("ram_gb", "16");
            assertThat(encontrado.totalElements()).isEqualTo(1);
            assertThat(encontrado.totalPages()).isEqualTo(1);
            assertThat(encontrado.eligibleCount()).isEqualTo(1);
            assertThat(encontrado.facets()).containsKey("ram_gb");
            assertThat(encontrado.facets().get("ram_gb")).containsEntry("16", 1L);
        }

        assertThat(contar(a, "select count(*) from product where tenant_id = ? and search_text like '%portatil%'", a))
                .isEqualTo(1);
        assertThat(contar(a, "select count(*) from sku where tenant_id = ? and sku_code = 'BUS-LAP-14-16'", a)).isEqualTo(1);
        // La RLS de B no ve el producto de A.
        assertThat(contar(b, "select count(*) from product where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from product where tenant_id = ? and search_text like '%portatil%'", a))
                .isZero();

        // El indice GIN trigram de V7_2 existe.
        Integer trgm = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, a.toString());
            return jdbc.queryForObject(
                    "select count(*) from pg_indexes where indexname = 'idx_product_search_text_trgm'", Integer.class);
        });
        assertThat(trgm).isEqualTo(1);

        // Escritura cruzada (tenant B con el SKU de A): la RLS la rechaza.
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("""
                    insert into sku_attribute_value (id, tenant_id, sku_id, attribute_id, raw_value, normalized_value)
                    values (?, ?, ?, ?, '32', '32')
                    """, UUID.randomUUID(), b, skuA, attrA);
        })).isInstanceOf(DataAccessException.class);

        // En B el partner de A no existe (404) y un partner de B no ve el catalogo de A.
        UUID partnerB;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(b)) {
            partnerB = crearPartner(actor, "CO", "ENTERPRISE");
        }
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(b)) {
            CatalogSearchResponse deB = catalogQueryService.search(null, null, null, null, partnerB, null, null);
            assertThat(deB.items()).isEmpty();
            assertThat(deB.totalElements()).isZero();
            assertThat(deB.eligibleCount()).isZero();
            assertThat(deB.facets()).isEmpty();
            assertThatThrownBy(() -> catalogQueryService.search(null, null, null, null, partnerA, null, null))
                    .isInstanceOf(DomainException.class)
                    .hasMessageContaining("Partner no encontrado");
        }
    }

    @Test
    void la_elegibilidad_se_recalcula_en_cada_busqueda() {
        UUID tenant = crearTenant("BUS");
        UUID actor = UUID.randomUUID();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            UUID partner = crearPartner(actor, "CO", "ENTERPRISE");
            UUID manufacturerId = crearFabricante(actor);
            UUID authorizationId = manufacturerService.grant(manufacturerId, new GrantAuthorizationRequest(partner,
                    AuthorizationType.RESELLER, "CO", "ENTERPRISE", DESDE, HASTA), actor).id();
            contractService.activate(contratoActivo(actor, partner, manufacturerId), actor);
            UUID catalogId = catalogId(actor);
            UUID categoryId = categoria(actor, catalogId);
            catalogService.defineAttribute(new DefineAttributeRequest(catalogId, "ram_gb", "Memoria RAM",
                    AttributeType.NUMBER, "GB", true), actor);
            UUID productId = productService.createProduct(new CreateProductRequest(catalogId, manufacturerId,
                    categoryId, ProductType.HARDWARE, "Portátil Nexsys 14", null), actor).id();
            productService.addSku(productId, new AddSkuRequest("ree-lap-14-16", "Laptop 16GB 512GB", "unit",
                    "standard", null, null, Map.of("ram_gb", 16)), actor);
            publicationService.publish(productId, actor);

            assertThat(catalogQueryService.search("portatil 16", "ram_gb=16", categoryId, null, partner, 0, 10)
                    .items()).hasSize(1);

            // Revocar la autorizacion en la misma transaccion del caso de uso: la siguiente busqueda es vacia.
            manufacturerService.revoke(manufacturerId, authorizationId, new RevokeAuthorizationRequest("prueba"),
                    actor);
            CatalogSearchResponse trasRevocar = catalogQueryService.search("portatil 16", "ram_gb=16", categoryId,
                    null, partner, 0, 10);
            assertThat(trasRevocar.items()).isEmpty();
            assertThat(trasRevocar.eligibleCount()).isZero();
            assertThat(trasRevocar.facets()).isEmpty();
        }
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private UUID crearFabricante(UUID actor) {
        return manufacturerService.register(new RegisterManufacturerRequest(
                "MFR-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Fabricante Busqueda", "Marca",
                "CO", "https://example.test", null), actor).id();
    }

    private UUID crearPartner(UUID actor, String territory, String segment) {
        return partnerService.register(new RegisterPartnerRequest(
                "BUS-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Partner Busqueda S.A.S.",
                PartnerType.RESELLER, "GOLD", new BigDecimal("5000000"), "COP", null, territory, segment, 30),
                actor).id();
    }

    private void autorizarYContratar(UUID actor, UUID partnerId, UUID manufacturerId) {
        manufacturerService.grant(manufacturerId, new GrantAuthorizationRequest(partnerId, AuthorizationType.RESELLER,
                "CO", "ENTERPRISE", DESDE, HASTA), actor);
        contractService.activate(contratoActivo(actor, partnerId, manufacturerId), actor);
    }

    private UUID contratoActivo(UUID actor, UUID partnerId, UUID manufacturerId) {
        UUID contractId = contractService.sign(new SignContractRequest(partnerId, manufacturerId,
                "CTR-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), ContractType.FRAMEWORK, "COP",
                DESDE, HASTA, 30, new BigDecimal("1000000"), false), actor).id();
        try {
            contractService.addRule(contractId, new AddContractRuleRequest(ContractRuleType.DISCOUNT,
                    ContractRuleScope.MANUFACTURER, null, json.readTree("{\"percent\":5}"), 100, true), actor);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        return contractId;
    }

    private UUID catalogId(UUID actor) {
        return catalogService.createCatalog(new CreateCatalogRequest("Catálogo Busqueda", "COP", null), actor).id();
    }

    private UUID categoria(UUID actor, UUID catalogId) {
        return catalogService.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor).id();
    }

    private int contar(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }
}

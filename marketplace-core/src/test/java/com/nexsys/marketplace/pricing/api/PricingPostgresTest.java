package com.nexsys.marketplace.pricing.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.ProductPublicationService;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.domain.ProductType;
import com.nexsys.marketplace.network.app.AddContractRuleRequest;
import com.nexsys.marketplace.network.app.ContractService;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.app.SignContractRequest;
import com.nexsys.marketplace.network.domain.ContractRuleScope;
import com.nexsys.marketplace.network.domain.ContractRuleType;
import com.nexsys.marketplace.network.domain.ContractType;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.pricing.app.PriceCalculationRequest;
import com.nexsys.marketplace.pricing.app.PriceCalculationResponse;
import com.nexsys.marketplace.pricing.app.PriceCalculationService;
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
import java.sql.Date;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-15 sobre PostgreSQL real: la resolucion de lista usa la lista del contrato vigente del partner y
 * fabricante por encima de la lista por tier y de la publica; {@code price_calculation} es inmutable por
 * trigger (ni UPDATE ni DELETE); la RLS aisla los calculos por tenant y rechaza escrituras cruzadas.
 */
class PricingPostgresTest extends AbstractPostgresTest {

    private static final LocalDate DESDE = LocalDate.of(2020, 1, 1);
    private static final LocalDate HASTA = LocalDate.of(2099, 12, 31);

    @Autowired
    private PriceCalculationService priceCalculationService;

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
    void la_lista_del_contrato_gana_y_el_calculo_es_inmutable_y_aislado_por_rls() throws Exception {
        UUID tenant = crearTenant("PRC");
        UUID otro = crearTenant("PRC");
        UUID actor = UUID.randomUUID();
        UUID partner;
        UUID sku;
        UUID contrato;
        UUID listaContrato = UUID.randomUUID();
        UUID calculationId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            partner = partnerService.register(new RegisterPartnerRequest("PRC-" + sufijo(), "Partner Precios",
                    PartnerType.RESELLER, "GOLD", new BigDecimal("5000000"), "COP", null, "CO", "ENTERPRISE", 30),
                    actor).id();
            UUID manufacturerId = manufacturerService.register(new RegisterManufacturerRequest("MFR-" + sufijo(),
                    "Fabricante Precios", "Marca", "CO", "https://example.test", null), actor).id();
            contrato = contractService.sign(new SignContractRequest(partner, manufacturerId, "CTR-" + sufijo(),
                    ContractType.FRAMEWORK, "COP", DESDE, HASTA, 30, new BigDecimal("1000000"), false), actor).id();
            contractService.addRule(contrato, new AddContractRuleRequest(ContractRuleType.DISCOUNT,
                    ContractRuleScope.MANUFACTURER, null, json.readTree("{\"percent\":5}"), 100, true), actor);
            contractService.activate(contrato, actor);
            UUID catalogId = catalogService.createCatalog(new CreateCatalogRequest("Catálogo Precios", "COP", null),
                    actor).id();
            UUID categoryId = catalogService.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null),
                    actor).id();
            UUID productId = productService.createProduct(new CreateProductRequest(catalogId, manufacturerId,
                    categoryId, ProductType.HARDWARE, "Portátil Nexsys 14", null), actor).id();
            sku = productService.addSku(productId, new AddSkuRequest("prc-lap-14", "Laptop 16GB 512GB", "unit",
                    "standard", null, null, Map.of()), actor).id();
            publicationService.publish(productId, actor);

            // Tres listas vigentes: contrato (800), tier GOLD (900) y publica (1000).
            insertarLista(tenant, manufacturerId, "Lista contrato", "800.0000", sku, true, contrato, null,
                    listaContrato);
            insertarLista(tenant, manufacturerId, "Lista tier", "900.0000", sku, false, null, "GOLD", UUID.randomUUID());
            insertarLista(tenant, manufacturerId, "Lista pública", "1000.0000", sku, true, null, null,
                    UUID.randomUUID());

            PriceCalculationResponse calculo = priceCalculationService.calculate(
                    new PriceCalculationRequest(partner, sku, 3, null), actor);
            calculationId = calculo.id();
            assertThat(calculo.finalPrice()).isEqualTo("2400.00");
            assertThat(calculo.breakdown().get(0).path("result").asText()).isEqualTo("Lista contrato");
            assertThat(calculo.priceListId()).isEqualTo(listaContrato);
            Integer guardados = transactions.execute(status -> {
                jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
                return jdbc.queryForObject(
                        "select count(*) from price_calculation where tenant_id = ? and sku_id = ?", Integer.class,
                        tenant, sku);
            });
            assertThat(guardados).isEqualTo(1);
        }

        // Inmutable: ni UPDATE ni DELETE (trigger de V9).
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            jdbc.update("update price_calculation set final_price = 1 where id = ?", calculationId);
        })).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            jdbc.update("delete from price_calculation where id = ?", calculationId);
        })).isInstanceOf(DataAccessException.class);

        // RLS: el tenant B no ve el calculo de A (404 en el servicio) ni puede insertar con el tenant de A.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThatThrownBy(() -> priceCalculationService.get(calculationId))
                    .isInstanceOf(DomainException.class)
                    .hasMessageContaining("Calculo de precio no encontrado");
            assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
                jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, otro.toString());
                jdbc.update("""
                        insert into price_calculation (id, tenant_id, partner_id, sku_id, quantity, currency, base_price,
                            discount_total, final_price, breakdown_json, inputs_hash, calculated_at, as_of)
                        values (?, ?, ?, ?, 1, 'COP', 1, 0, 1, '[1]'::jsonb, repeat('a', 64), now(), current_date)
                        """, UUID.randomUUID(), tenant, partner, sku);
            })).isInstanceOf(DataAccessException.class);
        }
    }

    private void insertarLista(UUID tenant, UUID manufacturerId, String name, String price, UUID skuId,
                               boolean isPublic, UUID contractId, String tier, UUID listId) {
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            jdbc.update("""
                            insert into price_list (id, tenant_id, manufacturer_id, name, currency, valid_from, valid_to,
                                                    status, version, is_public, partner_tier, contract_id)
                            values (?, ?, ?, ?, 'COP', ?, ?, 'ACTIVE', 0, ?, ?, ?)
                            """, listId, tenant, manufacturerId, name, Date.valueOf(DESDE), Date.valueOf(HASTA),
                    isPublic, tier, contractId);
            jdbc.update("""
                            insert into price_list_item (id, tenant_id, price_list_id, sku_id, list_price,
                                                         minimum_quantity, term_months, price_basis, priority)
                            values (?, ?, ?, ?, ?, 1, null, 'PER_UNIT', 0)
                            """, UUID.randomUUID(), tenant, listId, skuId, new BigDecimal(price));
        });
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private static String sufijo() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}

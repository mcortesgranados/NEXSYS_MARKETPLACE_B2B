package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.ProductPublicationService;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.domain.ProductType;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.pricing.app.AddPriceListItemRequest;
import com.nexsys.marketplace.pricing.app.AddPriceRuleRequest;
import com.nexsys.marketplace.pricing.app.CreateDiscountPolicyRequest;
import com.nexsys.marketplace.pricing.app.CreatePriceListRequest;
import com.nexsys.marketplace.pricing.app.DiscountApprovalService;
import com.nexsys.marketplace.pricing.app.DiscountPolicyService;
import com.nexsys.marketplace.pricing.app.PriceCalculationRequest;
import com.nexsys.marketplace.pricing.app.PriceCalculationResponse;
import com.nexsys.marketplace.pricing.app.PriceCalculationService;
import com.nexsys.marketplace.pricing.app.PriceListService;
import com.nexsys.marketplace.pricing.domain.AdjustmentType;
import com.nexsys.marketplace.pricing.domain.PriceBasis;
import com.nexsys.marketplace.pricing.domain.PriceRuleScope;
import com.nexsys.marketplace.pricing.domain.PriceRuleType;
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
 * WF-17 sobre PostgreSQL real: con una politica de tope 20 % y umbral 10 % (por partner), una regla del
 * 25 % limita el descuento al tope y crea la solicitud PENDING; la aprobacion es visible en su tenant y
 * no en otro. La RLS de {@code discount_policy}, {@code discount_approval} y {@code price_rule} aisla por
 * tenant y rechaza escrituras cruzadas.
 */
class DiscountPostgresTest extends AbstractPostgresTest {

    @Autowired
    private PriceListService priceLists;

    @Autowired
    private PriceCalculationService pricing;

    @Autowired
    private DiscountPolicyService discountPolicies;

    @Autowired
    private DiscountApprovalService discountApprovals;

    @Autowired
    private CatalogService catalog;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductPublicationService publication;

    @Autowired
    private ManufacturerService manufacturers;

    @Autowired
    private PartnerService partners;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void tope_y_aprobacion_bajo_rls_con_escritura_cruzada_rechazada() {
        UUID a = crearTenant();
        UUID b = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID partner;
        UUID sku;
        UUID approvalId;
        UUID ruleId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            String s = sufijo();
            UUID manufacturer = manufacturers.register(new RegisterManufacturerRequest("MFR-" + s, "Fabricante " + s,
                    "Marca", "CO", "https://example.test", null), actor).id();
            partner = partners.register(new RegisterPartnerRequest("P-" + s, "Partner " + s, PartnerType.RESELLER,
                    "GOLD", new BigDecimal("100000"), "COP", null, "CO", "ENTERPRISE", 30), actor).id();
            UUID catalogId = catalog.createCatalog(new CreateCatalogRequest("Catálogo " + s, "COP", null), actor).id();
            UUID categoryId = catalog.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor).id();
            UUID productId = products.createProduct(new CreateProductRequest(catalogId, manufacturer, categoryId,
                    ProductType.HARDWARE, "Portátil Nexsys 14", null), actor).id();
            sku = products.addSku(productId, new AddSkuRequest("NEX-" + s, "Laptop 16GB", "unit", "standard", null, null,
                    Map.of()), actor).id();
            publication.publish(productId, actor);

            var list = priceLists.create(new CreatePriceListRequest(manufacturer, "Lista pública " + s, "COP",
                    LocalDate.of(2020, 1, 1), LocalDate.of(2099, 12, 31), null, null, true), actor);
            priceLists.addItem(list.id(), new AddPriceListItemRequest(sku, new BigDecimal("1000.0000"), 1, null,
                    PriceBasis.PER_UNIT, 0), actor);
            var withRule = priceLists.addRule(list.id(), new AddPriceRuleRequest(PriceRuleType.PROMOTION,
                    PriceRuleScope.MANUFACTURER, null, null, AdjustmentType.PERCENT, new BigDecimal("25"), 10, true,
                    null, null), actor);
            ruleId = withRule.rules().get(0).id();
            priceLists.publish(list.id(), actor);
            discountPolicies.create(new CreateDiscountPolicyRequest(null, partner, null, new BigDecimal("20"),
                    new BigDecimal("10")), actor);

            PriceCalculationResponse calculo = pricing.calculate(new PriceCalculationRequest(partner, sku, 1, null),
                    actor);
            assertThat(calculo.finalPrice()).isEqualTo("800.00");
            assertThat(calculo.discountTotal()).isEqualTo("200.0000");
            assertThat(calculo.requiresApproval()).isTrue();
            assertThat(calculo.discountCapApplied()).isTrue();
            approvalId = calculo.approvalId();
            assertThat(approvalId).isNotNull();
            assertThat(priceLists.get(list.id()).revision()).isEqualTo(1);
        }

        // RLS: en el tenant B no se ve la aprobacion, ni la regla, ni la politica; la escritura cruzada falla.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(b)) {
            assertThatThrownBy(() -> discountApprovals.get(approvalId)).isInstanceOf(DomainException.class);
            assertThat(discountPolicies.list()).isEmpty();
            assertThat(contarEnB(b, "select count(*) from price_rule where id = ?", ruleId)).isZero();
            assertThat(contarEnB(b, "select count(*) from discount_approval where id = ?", approvalId)).isZero();
            assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
                jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
                jdbc.update("""
                        insert into discount_policy (id, tenant_id, max_discount_percent, approval_threshold_percent)
                        values (?, ?, 5, 1)
                        """, UUID.randomUUID(), a);
            })).isInstanceOf(DataAccessException.class);
        }
    }

    private int contarEnB(UUID tenant, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }

    private UUID crearTenant() {
        String code = "DSC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant DSC", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }

    private static String sufijo() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}

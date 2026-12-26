package com.nexsys.marketplace.pricing.app;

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
import com.nexsys.marketplace.pricing.domain.AdjustmentType;
import com.nexsys.marketplace.pricing.domain.PriceBasis;
import com.nexsys.marketplace.pricing.domain.PriceRuleScope;
import com.nexsys.marketplace.pricing.domain.PriceRuleType;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractH2Test;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WF-17 de extremo a extremo sobre H2 con los servicios reales: una regla del 25 % con tope del 20 %
 * (umbral 10 %) deja el precio en 800.00 (descuento limitado a 200.0000), marca {@code requiresApproval}
 * y crea una solicitud PENDING; aprobarla la deja APPROVED y aprobar dos veces es 409; un segundo calculo
 * con rechazo queda REJECTED con motivo.
 */
class DiscountApprovalFlowTest extends AbstractH2Test {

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

    @Test
    void tope_limita_el_descuento_y_la_aprobacion_sigue_pending_hasta_decidirse() {
        UUID tenant = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            UUID manufacturer = manufacturers.register(new RegisterManufacturerRequest("MFR-" + s, "Fabricante " + s,
                    "Marca", "CO", "https://example.test", null), actor).id();
            UUID partner = partners.register(new RegisterPartnerRequest("P-" + s, "Partner " + s, PartnerType.RESELLER,
                    "GOLD", new BigDecimal("100000"), "COP", null, "CO", "ENTERPRISE", 30), actor).id();
            UUID catalogId = catalog.createCatalog(new CreateCatalogRequest("Catálogo " + s, "COP", null), actor).id();
            UUID categoryId = catalog.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor).id();
            UUID productId = products.createProduct(new CreateProductRequest(catalogId, manufacturer, categoryId,
                    ProductType.HARDWARE, "Portátil Nexsys 14", null), actor).id();
            UUID skuId = products.addSku(productId, new AddSkuRequest("NEX-" + s, "Laptop 16GB", "unit", "standard",
                    null, null, Map.of()), actor).id();
            publication.publish(productId, actor);

            PriceListResponse list = priceLists.create(new CreatePriceListRequest(manufacturer, "Lista pública " + s,
                    "COP", LocalDate.of(2020, 1, 1), LocalDate.of(2099, 12, 31), null, null, true), actor);
            priceLists.addItem(list.id(), new AddPriceListItemRequest(skuId, new BigDecimal("1000.0000"), 1, null,
                    PriceBasis.PER_UNIT, 0), actor);
            priceLists.addRule(list.id(), new AddPriceRuleRequest(PriceRuleType.PROMOTION, PriceRuleScope.MANUFACTURER,
                    null, null, AdjustmentType.PERCENT, new BigDecimal("25"), 10, true, null, null), actor);
            priceLists.publish(list.id(), actor);

            DiscountPolicyResponse policy = discountPolicies.create(new CreateDiscountPolicyRequest(null, partner, null,
                    new BigDecimal("20"), new BigDecimal("10")), actor);
            assertEquals("20.0000", policy.maxDiscountPercent());
            assertEquals(1, discountPolicies.list().size());

            // 25 % pedido (250.0000) > tope 20 % -> descuento limitado a 200.0000 y precio 800.00.
            PriceCalculationResponse calculo = pricing.calculate(new PriceCalculationRequest(partner, skuId, 1, null),
                    actor);
            assertEquals("1000.0000", calculo.basePrice());
            assertEquals("200.0000", calculo.discountTotal());
            assertEquals("800.00", calculo.finalPrice());
            assertTrue(calculo.requiresApproval());
            assertTrue(calculo.discountCapApplied());
            assertEquals("20.0000", calculo.effectiveCapPercent());
            assertNotNull(calculo.approvalId());
            assertEquals("20.0000", calculo.breakdown().get(3).path("rate").asText());

            DiscountApprovalResponse aprobacion = discountApprovals.get(calculo.approvalId());
            assertEquals("PENDING", aprobacion.status());
            assertEquals("25.0000", aprobacion.requestedDiscountPercent());
            assertEquals("20.0000", aprobacion.allowedDiscountPercent());

            DiscountApprovalResponse aprobada = discountApprovals.approve(aprobacion.id(),
                    new DiscountApprovalDecisionRequest("Margen aprobado por gerencia"), actor);
            assertEquals("APPROVED", aprobada.status());
            assertEquals(actor, aprobada.decidedBy());
            DomainException otraVez = assertThrows(DomainException.class, () -> discountApprovals.approve(
                    aprobacion.id(), new DiscountApprovalDecisionRequest(null), actor));
            assertEquals(ErrorCode.ILLEGAL_STATE_TRANSITION, otraVez.errorCode());

            // Segundo calculo: la solicitud se rechaza con motivo.
            PriceCalculationResponse segundo = pricing.calculate(new PriceCalculationRequest(partner, skuId, 1, null),
                    actor);
            assertNotNull(segundo.approvalId());
            DiscountApprovalResponse rechazada = discountApprovals.reject(segundo.approvalId(),
                    new DiscountApprovalDecisionRequest("Descuento fuera de politica"), actor);
            assertEquals("REJECTED", rechazada.status());
            assertEquals("Descuento fuera de politica", rechazada.reason());
        }
    }
}

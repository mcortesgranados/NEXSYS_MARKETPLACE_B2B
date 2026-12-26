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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WF-16 de extremo a extremo sobre H2 con los servicios reales: lista DRAFT -> items -> reglas -> publish
 * ({@code PriceListPublished} en outbox) -> calculo con precedencia (FIXED por unidad no stackable que
 * cierra su ambito, PERCENT omitida y PERCENT del fabricante que si aplica) -> revise (revision 2, la
 * anterior INACTIVE) -> publish y recalculo con la nueva revision. La lista publicada no se edita.
 */
class PriceRuleFlowTest extends AbstractH2Test {

    private static final LocalDate DESDE = LocalDate.of(2020, 1, 1);
    private static final LocalDate HASTA = LocalDate.of(2099, 12, 31);

    @Autowired
    private PriceListService priceLists;

    @Autowired
    private PriceCalculationService pricing;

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
    void publica_con_reglas_revisa_y_calcula_con_precedencia() {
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
                    "COP", DESDE, HASTA, null, null, true), actor);
            assertEquals("DRAFT", list.status());
            assertEquals(1, list.revision());
            priceLists.addItem(list.id(), new AddPriceListItemRequest(skuId, new BigDecimal("1000.0000"), 1, null,
                    PriceBasis.PER_UNIT, 0), actor);
            priceLists.addRule(list.id(), new AddPriceRuleRequest(PriceRuleType.PROMOTION, PriceRuleScope.SKU, skuId,
                    null, AdjustmentType.FIXED, new BigDecimal("50"), 10, false, null, null), actor);
            priceLists.addRule(list.id(), new AddPriceRuleRequest(PriceRuleType.PROMOTION, PriceRuleScope.SKU, skuId,
                    null, AdjustmentType.PERCENT, new BigDecimal("5"), 20, true, null, null), actor);
            PriceListResponse published = priceLists.publish(list.id(), actor);
            assertEquals("ACTIVE", published.status());
            assertEquals(2, published.rules().size());

            // Publicada: no se le agregan items ni reglas.
            DomainException inmutable = assertThrows(DomainException.class, () -> priceLists.addItem(list.id(),
                    new AddPriceListItemRequest(skuId, new BigDecimal("900.0000"), 5, null, PriceBasis.PER_UNIT, 0),
                    actor));
            assertEquals(ErrorCode.ILLEGAL_STATE_TRANSITION, inmutable.errorCode());

            // 3000 - FIXED 50x3 = 2850 (no stackable, cierra SKU:SKU) -> PERCENT SKU omitida -> 2565.00.
            PriceCalculationResponse calculo = pricing.calculate(new PriceCalculationRequest(partner, skuId, 3, null),
                    actor);
            assertEquals("3000.0000", calculo.basePrice());
            assertEquals("150.0000", calculo.discountTotal());
            assertEquals("2850.00", calculo.finalPrice());
            assertEquals(1L, calculo.priceListVersion());
            assertTrue(calculo.breakdown().get(2).path("detail").asText().contains("Reglas aplicadas"));
            assertEquals("1", calculo.breakdown().get(2).path("rate").asText());

            // Revision: la ACTIVE pasa a INACTIVE y nace un DRAFT revision 2 con los mismos items y reglas.
            PriceListResponse draft = priceLists.revise(list.id(), actor);
            assertEquals(2, draft.revision());
            assertEquals("DRAFT", draft.status());
            assertEquals(1, draft.items().size());
            assertEquals(2, draft.rules().size());
            DomainException sinLista = assertThrows(DomainException.class, () -> pricing.calculate(
                    new PriceCalculationRequest(partner, skuId, 3, null), actor));
            assertEquals(ErrorCode.PRICE_NOT_FOUND, sinLista.errorCode());

            priceLists.publish(draft.id(), actor);
            PriceCalculationResponse conRevision2 = pricing.calculate(new PriceCalculationRequest(partner, skuId, 3,
                    null), actor);
            assertEquals(2L, conRevision2.priceListVersion());
            assertEquals(calculo.finalPrice(), conRevision2.finalPrice());
            assertNotEquals(calculo.inputsHash(), conRevision2.inputsHash());
        }
    }
}

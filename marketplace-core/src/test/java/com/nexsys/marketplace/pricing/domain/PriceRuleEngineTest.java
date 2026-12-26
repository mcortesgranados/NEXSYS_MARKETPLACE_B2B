package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WF-16: precedencia de reglas (prioridad y especificidad), pila stackable, corte por ambito de la no
 * stackable, vigencia y condicion de cantidad, y su efecto en el desglose y el hash de {@link PricingEngine}.
 */
class PriceRuleEngineTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID LIST = UUID.randomUUID();
    private static final UUID SKU = UUID.randomUUID();
    private static final UUID PRODUCT = UUID.randomUUID();
    private static final UUID CATEGORY = UUID.randomUUID();
    private static final UUID MANUFACTURER = UUID.randomUUID();
    private static final UUID OTHER_MANUFACTURER = UUID.randomUUID();
    private static final LocalDate HOY = LocalDate.of(2026, 6, 15);
    private static final PriceContext CONTEXT = new PriceContext(SKU, PRODUCT, CATEGORY, MANUFACTURER, 10);

    private static PriceRule rule(PriceRuleScope scope, UUID scopeRef, AdjustmentType type, String value, int priority,
                                  boolean stackable, String conditions, LocalDate from, LocalDate to) {
        return PriceRule.create(TENANT, LIST, PriceRuleType.PROMOTION, scope, scopeRef, conditions, type,
                new BigDecimal(value), priority, stackable, from, to);
    }

    @Test
    void ordena_por_prioridad_y_en_empate_por_especificidad_sin_depender_del_orden_de_entrada() {
        PriceRule fabricante = rule(PriceRuleScope.MANUFACTURER, MANUFACTURER, AdjustmentType.PERCENT, "5", 100, true, null, null, null);
        PriceRule categoria = rule(PriceRuleScope.CATEGORY, CATEGORY, AdjustmentType.PERCENT, "10", 100, true, null, null, null);
        PriceRule producto = rule(PriceRuleScope.PRODUCT, PRODUCT, AdjustmentType.PERCENT, "15", 100, true, null, null, null);
        PriceRule sku = rule(PriceRuleScope.SKU, SKU, AdjustmentType.PERCENT, "20", 100, true, null, null, null);
        List<PriceRule> esperadas = PriceRuleEngine.applicableRules(List.of(fabricante, categoria, producto, sku), CONTEXT, HOY);
        assertEquals(List.of(sku.getId(), producto.getId(), categoria.getId(), fabricante.getId()),
                esperadas.stream().map(PriceRule::getId).toList());

        // El resultado no depende del orden de entrada: se permuta 30 veces con semilla fija.
        PricingInputs inputs = new PricingInputs(TENANT, UUID.randomUUID(), SKU, 10, null);
        PricedSku pricedSku = new PricedSku(SKU, "NEX-LAP", "PERPETUAL", null);
        PriceSource source = new PriceSource(LIST, "Lista", 1L, "COP", null, UUID.randomUUID(),
                new BigDecimal("1000.0000"), PriceBasis.PER_UNIT, 1, null);
        Instant ahora = Instant.parse("2026-06-15T15:00:00Z");
        PricingResult base = PricingEngine.calculate(inputs, pricedSku, source, ahora,
                PricingEngine.DEFAULT_VALIDITY_TTL, HOY, esperadas, CONTEXT);
        List<PriceRule> original = new ArrayList<>(List.of(fabricante, categoria, producto, sku));
        Random random = new Random(42);
        for (int i = 0; i < 30; i++) {
            Collections.shuffle(original, random);
            PricingResult otra = PricingEngine.calculate(inputs, pricedSku, source, ahora,
                    PricingEngine.DEFAULT_VALIDITY_TTL, HOY, List.copyOf(original), CONTEXT);
            assertEquals(base.finalPrice(), otra.finalPrice());
            assertEquals(base.inputsHash(), otra.inputsHash());
            assertEquals(base.discountTotal(), otra.discountTotal());
        }
    }

    @Test
    void las_stackable_se_apilan_y_la_no_stackable_corta_solo_su_ambito() {
        PriceRule skuFijo = rule(PriceRuleScope.SKU, SKU, AdjustmentType.FIXED, "50", 10, false, null, null, null);
        PriceRule skuPorcentaje = rule(PriceRuleScope.SKU, SKU, AdjustmentType.PERCENT, "5", 20, true, null, null, null);
        PriceRule fabricante = rule(PriceRuleScope.MANUFACTURER, MANUFACTURER, AdjustmentType.PERCENT, "10", 30, true, null, null, null);
        PriceRule otroFabricante = rule(PriceRuleScope.MANUFACTURER, OTHER_MANUFACTURER, AdjustmentType.PERCENT, "50", 40, true, null, null, null);

        PriceRuleEngine.Outcome outcome = PriceRuleEngine.apply(new BigDecimal("1000.0000"),
                List.of(skuPorcentaje, skuFijo, fabricante, otroFabricante), CONTEXT);

        // 1000 - 50*10 = 500 (FIXED por unidad x cantidad, no stackable: cierra SKU:SKU)
        // la otra regla de SKU se omite; MANUFACTURER del mismo fabricante aplica 10 % sobre 500 = 50 -> 450;
        // la regla de OTRO fabricante tiene otro ambito (MANUFACTURER:otro) y sigue aplicando 50 % -> 225.
        assertEquals(new BigDecimal("775.0000"), outcome.discountTotal());
        assertEquals(new BigDecimal("225.0000"), outcome.resultAfter());
        assertEquals(3, outcome.applied().size());
        assertEquals(skuFijo.getId(), outcome.applied().get(0).ruleId());
        assertEquals(List.of(skuPorcentaje.getId()), outcome.blocked());
    }

    @Test
    void ignora_reglas_vencidas_futuras_o_con_min_quantity_no_alcanzada() {
        PriceRule vencida = rule(PriceRuleScope.SKU, SKU, AdjustmentType.PERCENT, "50", 10, true, null,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 14));
        PriceRule futura = rule(PriceRuleScope.SKU, SKU, AdjustmentType.PERCENT, "50", 10, true, null,
                LocalDate.of(2026, 6, 16), null);
        PriceRule volumen = rule(PriceRuleScope.PRODUCT, PRODUCT, AdjustmentType.PERCENT, "10", 10, true, "{\"minQuantity\":11}", null, null);
        PriceRule volumenOk = rule(PriceRuleScope.PRODUCT, PRODUCT, AdjustmentType.PERCENT, "10", 10, true, "{\"minQuantity\":10}", null, null);

        List<PriceRule> aplicables = PriceRuleEngine.applicableRules(List.of(vencida, futura, volumen, volumenOk),
                CONTEXT, HOY);

        assertEquals(List.of(volumenOk.getId()), aplicables.stream().map(PriceRule::getId).toList());
    }

    @Test
    void valida_ambito_ref_porcentaje_y_prioridad() {
        assertThrows(DomainException.class, () -> rule(PriceRuleScope.SKU, null, AdjustmentType.PERCENT, "10", 10, true, null, null, null));
        assertThrows(DomainException.class, () -> rule(PriceRuleScope.SKU, SKU, AdjustmentType.PERCENT, "101", 10, true, null, null, null));
        assertThrows(DomainException.class, () -> rule(PriceRuleScope.SKU, SKU, AdjustmentType.FIXED, "10", 1001, true, null, null, null));
        // FIXED por unidad: 25 x 10 = 250; PERCENT 10 % de 1000 = 100.
        assertEquals(new BigDecimal("250.0000"), rule(PriceRuleScope.SKU, SKU, AdjustmentType.FIXED, "25", 1, true, null, null, null)
                .discountFor(new BigDecimal("1000.0000"), 10));
        assertEquals(new BigDecimal("100.0000"), rule(PriceRuleScope.SKU, SKU, AdjustmentType.PERCENT, "10", 1, true, null, null, null)
                .discountFor(new BigDecimal("1000.0000"), 10));
        assertTrue(rule(PriceRuleScope.MANUFACTURER, null, AdjustmentType.PERCENT, "10", 1, true, null, null, null)
                .appliesTo(CONTEXT));
    }
}

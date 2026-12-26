package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** WF-15: calculo determinista, 7 pasos, bases de precio, piso/redondeo y hash de entradas. */
class PricingEngineTest {

    private static final Instant AHORA = Instant.parse("2026-06-15T15:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 6, 15);
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();
    private static final UUID SKU = UUID.randomUUID();
    private static final UUID LIST = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID();

    private static PricingInputs inputs(int quantity, Integer termMonths) {
        return new PricingInputs(TENANT, PARTNER, SKU, quantity, termMonths);
    }

    private static PriceSource source(String currency, String price, PriceBasis basis, LocalDate validTo) {
        return new PriceSource(LIST, "Lista de contrato", 3L, currency, validTo, ITEM, new BigDecimal(price), basis, 1,
                null);
    }

    @Test
    void por_unidad_emite_siete_pasos_y_conserva_la_vigencia_de_la_lista() {
        PricedSku sku = new PricedSku(SKU, "NEX-LAP14-16-512", "PERPETUAL", null);

        PricingResult result = PricingEngine.calculate(inputs(3, null), sku,
                source("COP", "1000.0000", PriceBasis.PER_UNIT, null), AHORA, Duration.ofHours(24), HOY);

        assertEquals(new BigDecimal("3000.0000"), result.basePrice());
        assertEquals(new BigDecimal("0.0000"), result.discountTotal());
        assertEquals(new BigDecimal("3000.00"), result.finalPrice());
        assertEquals("COP", result.currency());
        assertEquals(LIST, result.priceListId());
        assertEquals(3L, result.priceListVersion());
        assertFalse(result.floorApplied());
        assertEquals(64, result.inputsHash().length());
        assertEquals(AHORA.plus(Duration.ofHours(24)), result.validUntil());
        List<PricingStep> steps = result.steps();
        assertEquals(7, steps.size());
        assertEquals(List.of("PRICE_LIST", "BASE_PRICE", "RULES", "DISCOUNT_CAP", "FLOOR", "ROUNDING", "PERSISTENCE"),
                steps.stream().map(PricingStep::code).toList());
        assertEquals("1000.0000", steps.get(1).base());
        assertEquals("3000.0000", steps.get(1).result());
        assertEquals("3000.00", steps.get(5).result());
        assertTrue(steps.get(6).detail().contains(result.inputsHash()));

        // Lista que vence antes del TTL: validUntil = fin del dia de validTo (UTC).
        PricingResult conVigencia = PricingEngine.calculate(inputs(3, null), sku,
                source("COP", "1000.0000", PriceBasis.PER_UNIT, HOY), AHORA, Duration.ofHours(24), HOY);
        assertEquals(Instant.parse("2026-06-16T00:00:00Z"), conVigencia.validUntil());
    }

    @Test
    void por_asiento_multiplica_asientos_y_meses_y_por_termino_no_multiplica_meses() {
        PricedSku suscripcion = new PricedSku(SKU, "NEX-CLOUD-SEAT", "SUBSCRIPTION", 12);

        PricingResult asientos = PricingEngine.calculate(inputs(100, 12), suscripcion,
                source("COP", "10.0000", PriceBasis.PER_SEAT, null), AHORA, Duration.ofHours(24), HOY);
        assertEquals(new BigDecimal("12000.0000"), asientos.basePrice());
        assertEquals(new BigDecimal("12000.00"), asientos.finalPrice());

        PricingResult termino = PricingEngine.calculate(inputs(2, 12), suscripcion,
                source("COP", "1200.0000", PriceBasis.PER_TERM, null), AHORA, Duration.ofHours(24), HOY);
        assertEquals(new BigDecimal("2400.0000"), termino.basePrice());
    }

    @Test
    void suscripcion_o_base_por_asiento_sin_termino_es_422() {
        DomainException porSuscripcion = assertThrows(DomainException.class, () -> PricingEngine.calculate(
                inputs(10, null), new PricedSku(SKU, "NEX-CLOUD", "SUBSCRIPTION", 12),
                source("COP", "10.0000", PriceBasis.PER_UNIT, null), AHORA, Duration.ofHours(24), HOY));
        assertEquals(ErrorCode.SUBSCRIPTION_TERM_REQUIRED, porSuscripcion.errorCode());

        DomainException porBase = assertThrows(DomainException.class, () -> PricingEngine.calculate(
                inputs(10, null), new PricedSku(SKU, "NEX-LAP", "PERPETUAL", null),
                source("COP", "10.0000", PriceBasis.PER_SEAT, null), AHORA, Duration.ofHours(24), HOY));
        assertEquals(ErrorCode.SUBSCRIPTION_TERM_REQUIRED, porBase.errorCode());
    }

    @Test
    void redondea_a_unidades_menores_de_la_moneda() {
        PricedSku sku = new PricedSku(SKU, "NEX-LAP", "PERPETUAL", null);

        PricingResult yenes = PricingEngine.calculate(inputs(3, null), sku,
                source("JPY", "1000.5000", PriceBasis.PER_UNIT, null), AHORA, Duration.ofHours(24), HOY);
        assertEquals(new BigDecimal("3001.5000"), yenes.basePrice());
        assertEquals(new BigDecimal("3002"), yenes.finalPrice());

        PricingResult otraBase = PricingEngine.calculate(inputs(1, null), sku,
                source("COP", "10.0050", PriceBasis.PER_UNIT, null), AHORA, Duration.ofHours(24), HOY);
        assertEquals(new BigDecimal("10.01"), otraBase.finalPrice());
    }

    @Test
    void mismos_insumos_mismo_hash_y_cambiar_cantidad_termino_fecha_o_version_lo_cambia() {
        PricedSku sku = new PricedSku(SKU, "NEX-CLOUD", "SUBSCRIPTION", 12);
        PriceSource source = source("COP", "10.0000", PriceBasis.PER_SEAT, null);

        PricingResult primera = PricingEngine.calculate(inputs(100, 12), sku, source, AHORA, Duration.ofHours(24), HOY);
        PricingResult repeticion = PricingEngine.calculate(inputs(100, 12), sku, source, AHORA, Duration.ofHours(24), HOY);
        assertEquals(primera.inputsHash(), repeticion.inputsHash());
        assertEquals(primera.finalPrice(), repeticion.finalPrice());

        assertNotEquals(primera.inputsHash(), PricingEngine.calculate(inputs(101, 12), sku, source, AHORA,
                Duration.ofHours(24), HOY).inputsHash());
        assertNotEquals(primera.inputsHash(), PricingEngine.calculate(inputs(100, 24), sku, source, AHORA,
                Duration.ofHours(24), HOY).inputsHash());
        assertNotEquals(primera.inputsHash(), PricingEngine.calculate(inputs(100, 12), sku, source, AHORA,
                Duration.ofHours(24), HOY.plusDays(1)).inputsHash());
        PriceSource otraVersion = new PriceSource(LIST, "Lista de contrato", 4L, "COP", null, ITEM,
                new BigDecimal("10.0000"), PriceBasis.PER_SEAT, 1, null);
        assertNotEquals(primera.inputsHash(), PricingEngine.calculate(inputs(100, 12), sku, otraVersion, AHORA,
                Duration.ofHours(24), HOY).inputsHash());
    }
}

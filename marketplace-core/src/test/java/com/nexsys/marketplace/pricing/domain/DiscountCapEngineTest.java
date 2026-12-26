package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** WF-17: tope efectivo (minimo de politicas que cubren rol/partner/fabricante), umbral y aprobacion. */
class DiscountCapEngineTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();
    private static final UUID MANUFACTURER = UUID.randomUUID();
    private static final UUID OTHER_MANUFACTURER = UUID.randomUUID();
    private static final BigDecimal BASE = new BigDecimal("1000.0000");

    private static DiscountPolicy policy(String role, UUID partner, UUID manufacturer, String max, String threshold) {
        return DiscountPolicy.create(TENANT, role, partner, manufacturer, new BigDecimal(max), new BigDecimal(threshold));
    }

    @Test
    void sin_politica_aplicable_no_limita_ni_pide_aprobacion() {
        DiscountCapEngine.CapDecision decision = DiscountCapEngine.decide(BASE, new BigDecimal("300.0000"),
                List.of(policy(null, null, OTHER_MANUFACTURER, "10", "5")), Set.of("SALES"), PARTNER, MANUFACTURER);

        assertFalse(decision.policyApplied());
        assertEquals(new BigDecimal("300.0000"), decision.allowedDiscountTotal());
        assertEquals(new BigDecimal("700.0000"), decision.resultAfter());
        assertFalse(decision.capped());
        assertFalse(decision.requiresApproval());
    }

    @Test
    void descuento_bajo_el_umbral_se_aplica_sin_aprobacion() {
        DiscountCapEngine.CapDecision decision = DiscountCapEngine.decide(BASE, new BigDecimal("50.0000"),
                List.of(policy(null, PARTNER, null, "20", "10")), Set.of("SALES"), PARTNER, MANUFACTURER);

        assertTrue(decision.policyApplied());
        assertEquals(new BigDecimal("20.0000"), decision.effectiveCapPercent());
        assertEquals(new BigDecimal("10.0000"), decision.thresholdPercent());
        assertEquals(new BigDecimal("50.0000"), decision.allowedDiscountTotal());
        assertEquals(new BigDecimal("950.0000"), decision.resultAfter());
        assertFalse(decision.capped());
        assertFalse(decision.requiresApproval());
    }

    @Test
    void descuento_que_alcanza_el_umbral_pide_aprobacion() {
        DiscountCapEngine.CapDecision decision = DiscountCapEngine.decide(BASE, new BigDecimal("150.0000"),
                List.of(policy(null, PARTNER, null, "20", "10")), Set.of("SALES"), PARTNER, MANUFACTURER);

        assertEquals(new BigDecimal("150.0000"), decision.allowedDiscountTotal());
        assertEquals(new BigDecimal("850.0000"), decision.resultAfter());
        assertFalse(decision.capped());
        assertTrue(decision.requiresApproval());
    }

    @Test
    void descuento_sobre_el_tope_se_limita_y_pide_aprobacion_y_el_tope_es_el_minimo_que_cubre() {
        DiscountPolicy porPartner = policy(null, PARTNER, null, "20", "15");
        DiscountPolicy porRol = policy("SALES", null, null, "12", "8");
        DiscountPolicy porOtroRol = policy("FINANCE", null, null, "50", "40");

        DiscountCapEngine.CapDecision decision = DiscountCapEngine.decide(BASE, new BigDecimal("250.0000"),
                List.of(porPartner, porRol, porOtroRol), Set.of("SALES"), PARTNER, MANUFACTURER);

        assertEquals(new BigDecimal("12.0000"), decision.effectiveCapPercent());
        assertEquals(new BigDecimal("8.0000"), decision.thresholdPercent());
        assertTrue(decision.capped());
        assertTrue(decision.requiresApproval());
        assertEquals(new BigDecimal("120.0000"), decision.allowedDiscountTotal());
        assertEquals(new BigDecimal("880.0000"), decision.resultAfter());
        assertEquals(new BigDecimal("250.0000"), decision.requestedDiscountTotal());
    }

    @Test
    void valida_rangos_de_la_politica() {
        assertThrows(DomainException.class, () -> policy(null, null, null, "101", "10"));
        assertThrows(DomainException.class, () -> policy(null, null, null, "20", "21"));
        assertThrows(DomainException.class, () -> policy(null, null, null, "20", "-1"));
    }
}

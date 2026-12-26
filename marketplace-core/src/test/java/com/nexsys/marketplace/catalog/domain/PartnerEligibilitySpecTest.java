package com.nexsys.marketplace.catalog.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WF-11: la elegibilidad de catalogo de un partner replica las reglas de WF-05 (autorizacion ACTIVE,
 * vigente, territorio y segmento con comodin) y WF-08 (contrato ACTIVE vigente), con reloj fijo.
 */
class PartnerEligibilitySpecTest {

    private static final LocalDate HOY = LocalDate.of(2026, 6, 15);
    private static final UUID PARTNER = UUID.randomUUID();

    @Test
    void autorizacion_vigente_que_cubre_territorio_y_segmento_habilita() {
        PartnerEligibilitySpec spec = new PartnerEligibilitySpec(PARTNER, "CO", "CORPORATIVO", HOY);

        assertTrue(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "CO",
                "CORPORATIVO", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));
    }

    @Test
    void el_comodin_cubre_cualquier_territorio_o_segmento() {
        PartnerEligibilitySpec spec = new PartnerEligibilitySpec(PARTNER, "MX", "GOBIERNO", HOY);

        assertTrue(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "*", "*",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));
        assertTrue(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "*",
                "gobierno", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));
    }

    @Test
    void autorizacion_revocada_vencida_futura_o_de_otro_territorio_no_habilita() {
        PartnerEligibilitySpec spec = new PartnerEligibilitySpec(PARTNER, "CO", "CORPORATIVO", HOY);

        assertFalse(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "REVOKED", "CO",
                "CORPORATIVO", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))), "revocada");
        assertFalse(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "CO",
                "CORPORATIVO", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 6, 14))), "vencida ayer");
        assertFalse(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "CO",
                "CORPORATIVO", LocalDate.of(2026, 6, 16), LocalDate.of(2026, 12, 31))), "empieza manana");
        assertFalse(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "PE",
                "CORPORATIVO", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))), "otro territorio");
        assertFalse(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "CO",
                "PYME", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))), "otro segmento");
        // Los extremos son inclusivos.
        assertTrue(spec.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "CO",
                "CORPORATIVO", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15))), "mismo dia");
    }

    @Test
    void partner_sin_territorio_o_sin_segmento_no_queda_cubierto() {
        PartnerEligibilitySpec sinTerritorio = new PartnerEligibilitySpec(PARTNER, null, "CORPORATIVO", HOY);
        PartnerEligibilitySpec sinSegmento = new PartnerEligibilitySpec(PARTNER, "CO", " ", HOY);

        assertFalse(sinTerritorio.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "*",
                "*", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));
        assertFalse(sinSegmento.isAuthorized(new PartnerAuthorizationSnapshot(UUID.randomUUID(), "ACTIVE", "*",
                "*", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));
    }

    @Test
    void contrato_solo_cuenta_si_esta_activo_y_en_vigencia() {
        PartnerEligibilitySpec spec = new PartnerEligibilitySpec(PARTNER, "CO", "CORPORATIVO", HOY);
        UUID manufacturer = UUID.randomUUID();

        assertTrue(spec.hasActiveContract(new PartnerContractSnapshot(manufacturer, "ACTIVE",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));
        assertFalse(spec.hasActiveContract(new PartnerContractSnapshot(manufacturer, "DRAFT",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))), "DRAFT no habilita");
        assertFalse(spec.hasActiveContract(new PartnerContractSnapshot(manufacturer, "SUSPENDED",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))), "SUSPENDED no habilita");
        assertFalse(spec.hasActiveContract(new PartnerContractSnapshot(manufacturer, "EXPIRED",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))), "EXPIRED no habilita");
        assertFalse(spec.hasActiveContract(new PartnerContractSnapshot(manufacturer, "ACTIVE",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 14))), "vencido ayer");
        assertFalse(spec.hasActiveContract(new PartnerContractSnapshot(manufacturer, "ACTIVE",
                LocalDate.of(2026, 6, 16), LocalDate.of(2026, 12, 31))), "empieza manana");
    }

    @Test
    void elegibles_son_los_fabricantes_con_autorizacion_y_contrato_vigentes() {
        UUID ambos = UUID.randomUUID();
        UUID soloAutorizacion = UUID.randomUUID();
        UUID soloContrato = UUID.randomUUID();
        UUID contratoVencido = UUID.randomUUID();
        PartnerSnapshot partner = new PartnerSnapshot(PARTNER, "ACTIVE", "CO", "CORPORATIVO");
        List<PartnerAuthorizationSnapshot> authorizations = List.of(
                new PartnerAuthorizationSnapshot(ambos, "ACTIVE", "CO", "CORPORATIVO",
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)),
                new PartnerAuthorizationSnapshot(soloAutorizacion, "ACTIVE", "CO", "CORPORATIVO",
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)),
                new PartnerAuthorizationSnapshot(contratoVencido, "ACTIVE", "CO", "CORPORATIVO",
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        List<PartnerContractSnapshot> contracts = List.of(
                new PartnerContractSnapshot(ambos, "ACTIVE", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)),
                new PartnerContractSnapshot(soloContrato, "ACTIVE", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)),
                new PartnerContractSnapshot(contratoVencido, "ACTIVE", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 14)));

        Set<UUID> eligible = PartnerEligibilitySpec.eligibleManufacturers(partner, authorizations, contracts, HOY);

        assertEquals(Set.of(ambos), eligible);
    }

    @Test
    void partner_no_activo_o_sin_autorizaciones_no_tiene_fabricantes_elegibles() {
        UUID manufacturer = UUID.randomUUID();
        List<PartnerAuthorizationSnapshot> authorizations = List.of(new PartnerAuthorizationSnapshot(manufacturer,
                "ACTIVE", "CO", "CORPORATIVO", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        List<PartnerContractSnapshot> contracts = List.of(new PartnerContractSnapshot(manufacturer, "ACTIVE",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));

        assertTrue(PartnerEligibilitySpec.eligibleManufacturers(
                new PartnerSnapshot(PARTNER, "ACTIVE", "CO", "CORPORATIVO"), authorizations, contracts, HOY)
                .contains(manufacturer));
        assertTrue(PartnerEligibilitySpec.eligibleManufacturers(
                new PartnerSnapshot(PARTNER, "BLOCKED", "CO", "CORPORATIVO"), authorizations, contracts, HOY)
                .isEmpty());
        assertTrue(PartnerEligibilitySpec.eligibleManufacturers(
                new PartnerSnapshot(PARTNER, "ACTIVE", "CO", "CORPORATIVO"), List.of(), contracts, HOY)
                .isEmpty());
        assertTrue(PartnerEligibilitySpec.eligibleManufacturers(
                new PartnerSnapshot(PARTNER, "ACTIVE", "CO", "CORPORATIVO"), authorizations, List.of(), HOY)
                .isEmpty());
    }
}

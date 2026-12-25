package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PartnerTest {

    @Test
    void creaPartnerActivoConCredito() {
        Partner partner = Partner.create(
                UUID.randomUUID(),
                "res-100",
                "Reseller Cien S.A.S.",
                PartnerType.RESELLER,
                "gold",
                new BigDecimal("500000000"),
                "cop"
        );

        assertEquals("RES-100", partner.getCode());
        assertEquals("GOLD", partner.getTier());
        assertEquals("COP", partner.getCreditCurrency());
        assertEquals(PartnerStatus.ACTIVE, partner.getStatus());
    }

    @Test
    void rechazaCreditoNegativo() {
        assertThrows(DomainException.class, () -> Partner.create(
                UUID.randomUUID(),
                "res-101",
                "Reseller Ciento Uno",
                PartnerType.VAR,
                "silver",
                new BigDecimal("-1"),
                "COP"
        ));
    }

    @Test
    void bloqueaYActiva() {
        Partner partner = Partner.create(
                UUID.randomUUID(),
                "res-102",
                "Reseller Ciento Dos",
                PartnerType.ISV,
                "gold",
                BigDecimal.ZERO,
                "USD"
        );

        partner.block();
        assertEquals(PartnerStatus.BLOCKED, partner.getStatus());

        partner.activate();
        assertEquals(PartnerStatus.ACTIVE, partner.getStatus());
    }
}

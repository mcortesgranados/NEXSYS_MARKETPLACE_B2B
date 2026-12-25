package com.nexsys.marketplace.tenancy.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TenantTest {

    @Test
    void normalizaCodigoYMoneda() {
        Tenant tenant = Tenant.create("res-001", "Reseller Uno", TenantType.RESELLER, "cop", "America/Bogota");

        assertEquals("RES-001", tenant.getCode());
        assertEquals("COP", tenant.getCurrency());
        assertEquals(TenantStatus.ACTIVE, tenant.getStatus());
    }

    @Test
    void suspendeYNoPermiteSuspenderDosVeces() {
        Tenant tenant = Tenant.create("res-002", "Reseller Dos", TenantType.RESELLER, "COP", "America/Bogota");

        tenant.suspend();

        assertEquals(TenantStatus.SUSPENDED, tenant.getStatus());
        assertThrows(DomainException.class, tenant::suspend);
    }

    @Test
    void rechazaZonaHorariaInvalida() {
        assertThrows(DomainException.class, () ->
                Tenant.create("res-003", "Reseller Tres", TenantType.RESELLER, "COP", "Marte/Olympus")
        );
    }
}

package com.nexsys.marketplace.tenancy.app;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-03/WF-04 en H2 (sin RLS): el ciclo de vida del tenant escribe sus eventos en el outbox dentro de la
 * misma transaccion, y un estado invalido se rechaza con el catalogo. El aislamiento real se prueba en
 * {@code TenantIsolationTest} sobre PostgreSQL.
 */
class TenantLifecycleTest extends AbstractH2Test {

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void crear_emite_tenant_provisioned_en_el_outbox() {
        TenantResponse tenant = crear("PROV");

        Integer eventos = jdbc.queryForObject(
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'TenantProvisioned' and status = 'PENDING'",
                Integer.class, tenant.id());
        assertThat(eventos).isEqualTo(1);
    }

    @Test
    void suspender_y_reactivar_respetan_la_maquina_de_estados_y_emiten_evento() {
        TenantResponse tenant = crear("SUSP");

        TenantResponse suspendido = tenantService.suspend(tenant.id(), "Revision de cartera");
        assertThat(suspendido.status()).isEqualTo("SUSPENDED");

        Integer eventos = jdbc.queryForObject(
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'TenantSuspended'",
                Integer.class, tenant.id());
        assertThat(eventos).isEqualTo(1);

        assertThatThrownBy(() -> tenantService.suspend(tenant.id(), "otra vez"))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        TenantResponse reactivado = tenantService.reactivate(tenant.id());
        assertThat(reactivado.status()).isEqualTo("ACTIVE");
    }

    private TenantResponse crear(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(UUID.randomUUID())) {
            return tenantService.create(new CreateTenantRequest(
                    code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota"));
        }
    }
}

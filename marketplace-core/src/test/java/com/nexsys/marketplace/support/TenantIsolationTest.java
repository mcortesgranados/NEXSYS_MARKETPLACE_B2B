package com.nexsys.marketplace.support;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantResponse;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-04: aislamiento por tenant con PostgreSQL real y el rol de aplicacion (sin BYPASSRLS).
 * La garantia es la base: sin {@code app.tenant_id} no hay filas; con tenant A no se ve ni se escribe B.
 */
class TenantIsolationTest extends AbstractPostgresTest {

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void sin_contexto_no_se_ve_ninguna_fila_comercial() {
        TenantResponse a = crearTenant("A");
        insertarPartner(a.id(), "P-A");

        Integer sinContexto = jdbc.queryForObject("select count(*) from partner", Integer.class);
        Integer conContexto = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, a.id().toString());
            return jdbc.queryForObject("select count(*) from partner", Integer.class);
        });

        assertThat(sinContexto).isZero();
        assertThat(conContexto).isEqualTo(1);
    }

    @Test
    void el_tenant_b_no_ve_las_filas_de_a_y_el_acceso_cruzado_se_rechaza() {
        TenantResponse a = crearTenant("A");
        TenantResponse b = crearTenant("B");
        insertarPartner(a.id(), "P-A");

        Integer visiblesParaB = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.id().toString());
            return jdbc.queryForObject("select count(*) from partner where tenant_id = ?", Integer.class, a.id());
        });
        assertThat(visiblesParaB).isZero();

        // Escritura cruzada: el WITH CHECK de la politica la rechaza aunque el tenant_id venga en el INSERT.
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.id().toString());
            jdbc.update("""
                    INSERT INTO partner (id, tenant_id, code, legal_name, type, tier, status, credit_currency, created_at)
                    VALUES (?, ?, 'CROSS', 'Intruso', 'RESELLER', 'SILVER', 'ACTIVE', 'COP', now())
                    """, UUID.randomUUID(), a.id());
        })).isInstanceOf(DataAccessException.class);
    }

    @Test
    void el_servicio_de_aplicacion_respeta_el_ambito_de_tenant() {
        TenantResponse a = crearTenant("A");

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a.id())) {
            assertThat(tenantService.get(a.id()).code()).isEqualTo(a.code());
        }

        assertThatThrownBy(() -> tenantService.get(a.id()))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("Tenant no encontrado");

        UUID otro = UUID.randomUUID();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThatThrownBy(() -> tenantService.get(a.id()))
                    .isInstanceOf(DomainException.class)
                    .hasMessageContaining("Tenant no encontrado");
        }
    }

    private TenantResponse crearTenant(String prefix) {
        String code = (prefix + "-" + UUID.randomUUID().toString().substring(0, 8));
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota"));
    }

    private void insertarPartner(UUID tenantId, String code) {
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            jdbc.update("""
                    INSERT INTO partner (id, tenant_id, code, legal_name, type, tier, status, credit_currency, created_at)
                    VALUES (?, ?, ?, 'Partner de prueba', 'RESELLER', 'SILVER', 'ACTIVE', 'COP', now())
                    """, UUID.randomUUID(), tenantId, code);
        });
    }
}

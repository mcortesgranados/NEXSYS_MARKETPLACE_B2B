package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.app.AuthorizationResponse;
import com.nexsys.marketplace.network.app.GrantAuthorizationRequest;
import com.nexsys.marketplace.network.app.ManufacturerResponse;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RevokeAuthorizationRequest;
import com.nexsys.marketplace.network.domain.AuthorizationPolicy;
import com.nexsys.marketplace.network.domain.AuthorizationType;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-05 sobre PostgreSQL real: la RLS de {@code manufacturer_authorization} y {@code certification} aisla
 * a los tenants (B no ve las autorizaciones de A y la escritura cruzada se rechaza), y una revocacion
 * dentro de la misma transaccion de negocio deja de autorizar en la evaluacion siguiente.
 */
class ManufacturerPostgresTest extends AbstractPostgresTest {

    @Autowired
    private ManufacturerService manufacturerService;

    @Autowired
    private AuthorizationPolicy authorizationPolicy;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void rls_aisla_las_autorizaciones_y_certificaciones_entre_tenants() {
        UUID a = crearTenant("MFR");
        UUID b = crearTenant("MFR");
        UUID actor = UUID.randomUUID();
        UUID partnerA = insertarPartner(a, "PG-A");
        UUID manufacturerId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            manufacturerId = manufacturerService.register(new RegisterManufacturerRequest(
                    "PG-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Fabricante PG",
                    null, "CO", null, List.of()), actor).id();
            manufacturerService.grant(manufacturerId, new GrantAuthorizationRequest(partnerA,
                    AuthorizationType.RESELLER, "CO", "ENTERPRISE", LocalDate.parse("2026-01-01"),
                    LocalDate.parse("2026-12-31")), actor);
            manufacturerService.registerCertification(manufacturerId, new com.nexsys.marketplace.network.app
                    .RegisterCertificationRequest(partnerA, "SOL-PG", LocalDate.parse("2026-01-01"),
                    LocalDate.parse("2026-12-31")), actor);
        }

        assertThat(contar(a, "select count(*) from manufacturer_authorization where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(b, "select count(*) from manufacturer_authorization where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from certification where tenant_id = ?", a)).isZero();

        // Escritura cruzada: el WITH CHECK de la politica RLS la rechaza.
        UUID ajeno = UUID.randomUUID();
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("""
                    INSERT INTO manufacturer_authorization (id, tenant_id, manufacturer_id, partner_id,
                        authorization_type, territory, segment, status, valid_from, valid_to)
                    VALUES (?, ?, ?, ?, 'RESELLER', 'CO', 'ENTERPRISE', 'ACTIVE', DATE '2026-01-01', DATE '2026-12-31')
                    """, UUID.randomUUID(), a, manufacturerId, ajeno);
        })).isInstanceOf(DataAccessException.class);
    }

    @Test
    void revocar_en_la_misma_transaccion_deja_de_autorizar_en_la_evaluacion_siguiente() {
        UUID tenant = crearTenant("MFR");
        UUID actor = UUID.randomUUID();
        UUID partner = insertarPartner(tenant, "PG-REV");

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            ManufacturerResponse manufacturer = manufacturerService.register(new RegisterManufacturerRequest(
                    "REV-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Fabricante revocado",
                    null, "CO", null, null), actor);
            LocalDate from = LocalDate.parse("2026-01-01");
            LocalDate to = LocalDate.parse("2026-12-31");
            AuthorizationResponse authorization = manufacturerService.grant(manufacturer.id(),
                    new GrantAuthorizationRequest(partner, AuthorizationType.RESELLER, "CO", "ENTERPRISE", from, to),
                    actor);

            // La evaluacion lee bajo RLS: necesita una transaccion activa (la que fija app.tenant_id).
            assertThat(evaluar(partner, manufacturer.id(), from)).isTrue();

            manufacturerService.revoke(manufacturer.id(), authorization.id(),
                    new RevokeAuthorizationRequest("revocada en la misma transaccion"), actor);

            assertThat(evaluar(partner, manufacturer.id(), from)).isFalse();
            assertThat(contar(tenant,
                    "select count(*) from manufacturer_authorization where id = ? and status = 'REVOKED' and revoked_by = ?",
                    authorization.id(), actor)).isEqualTo(1);
        }
    }

    private boolean evaluar(UUID partnerId, UUID manufacturerId, LocalDate onDate) {
        Boolean authorized = transactions.execute(status ->
                authorizationPolicy.isAuthorized(partnerId, manufacturerId, "CO", "ENTERPRISE", onDate));
        return Boolean.TRUE.equals(authorized);
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private UUID insertarPartner(UUID tenantId, String code) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            jdbc.update("""
                    insert into partner (id, tenant_id, code, legal_name, type, tier, status, credit_limit,
                                         credit_currency, created_at, version)
                    values (?, ?, ?, ?, 'RESELLER', 'GOLD', 'ACTIVE', ?, 'COP', ?, 0)
                    """, id, tenantId, code, "Partner " + code, new BigDecimal("1000000"),
                    Timestamp.from(Instant.now()));
        });
        return id;
    }

    private int contar(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }
}

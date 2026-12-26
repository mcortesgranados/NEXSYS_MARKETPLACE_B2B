package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.identity.domain.ActorAttributesResolver;
import com.nexsys.marketplace.network.app.AddPartnerAddressRequest;
import com.nexsys.marketplace.network.app.AddPartnerContactRequest;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterEndCustomerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.domain.AddressType;
import com.nexsys.marketplace.network.domain.PartnerType;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-07 sobre PostgreSQL real: la RLS de {@code partner_contact}, {@code partner_address} y
 * {@code end_customer} aisla a los tenants, la escritura cruzada se rechaza, y el
 * {@code PartnerActorAttributesResolver} real resuelve {@code actor.partnerId} desde el contacto cuyo
 * correo coincide con la cuenta del usuario.
 */
class PartnerPostgresTest extends AbstractPostgresTest {

    @Autowired
    private PartnerService partnerService;

    @Autowired
    private ActorAttributesResolver actorAttributesResolver;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void rls_aisla_contactos_direcciones_y_clientes_finales() {
        UUID a = crearTenant("PAR");
        UUID b = crearTenant("PAR");
        UUID actor = UUID.randomUUID();
        UUID partnerId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            partnerId = partnerService.register(new RegisterPartnerRequest(
                    "PAR-A-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Partner A S.A.S.",
                    PartnerType.RESELLER, "GOLD", new BigDecimal("2000000"), "COP", null, "CO", "ENTERPRISE", 30),
                    actor).id();
            partnerService.addContact(partnerId, new AddPartnerContactRequest("Contacto A", "contacto.a@partner.test",
                    "3001112233", "CFO"), actor);
            partnerService.addAddress(partnerId, new AddPartnerAddressRequest(AddressType.FISCAL, "Calle 10 # 20-30",
                    "Bogota", "Cundinamarca", "CO", "110111"), actor);
            partnerService.registerEndCustomer(new RegisterEndCustomerRequest(partnerId, "Cliente Final A S.A.S.",
                    "900555111", "SMB", "CO"), actor);
        }

        assertThat(contar(a, "select count(*) from partner_contact where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from partner_address where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from end_customer where tenant_id = ?", a)).isEqualTo(1);

        assertThat(contar(b, "select count(*) from partner_contact where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from partner_address where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from end_customer where tenant_id = ?", a)).isZero();

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("insert into end_customer (id, tenant_id, reseller_id, legal_name, status) values (?, ?, ?, 'Cruzado', 'ACTIVE')",
                    UUID.randomUUID(), a, partnerId);
        })).isInstanceOf(DataAccessException.class);
    }

    @Test
    void el_resolver_lee_actor_partner_id_del_contacto_que_coincide_con_el_correo_de_la_cuenta() {
        UUID a = crearTenant("PAR");
        UUID b = crearTenant("PAR");
        UUID actor = UUID.randomUUID();
        String email = "duena-" + UUID.randomUUID().toString().substring(0, 6) + "@partner.test";
        UUID partnerId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            partnerId = partnerService.register(new RegisterPartnerRequest(
                    "PAR-R-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Partner Resolver S.A.S.",
                    PartnerType.RESELLER, "GOLD", new BigDecimal("1000000"), "COP", null, "CO", "ENTERPRISE", 30),
                    actor).id();
            partnerService.addContact(partnerId, new AddPartnerContactRequest("Duena", email, "3000000000", "OWNER"),
                    actor);
        }
        UUID userId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, a.toString());
            jdbc.update("""
                    insert into user_account (id, tenant_id, email, display_name, status, idp_subject, token_version)
                    values (?, ?, ?, 'Duena', 'ACTIVE', ?, 1)
                    """, userId, a, email, "sub-" + userId.toString().substring(0, 8));
        });

        Map<String, Object> attributes = resolveIn(a, userId);
        assertThat(attributes).containsEntry("partnerId", partnerId.toString());

        // En otro tenant el mismo usuario no resuelve partner alguno.
        assertThat(resolveIn(b, userId)).isEmpty();
        // Un usuario sin contacto no expone partnerId.
        assertThat(resolveIn(a, UUID.randomUUID())).isEmpty();
    }

    private Map<String, Object> resolveIn(UUID tenantId, UUID userId) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
            Map<String, Object> resolved = transactions.execute(status -> actorAttributesResolver.resolve(tenantId, userId, "sub"));
            return resolved == null ? Map.of() : resolved;
        }
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private int contar(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }
}

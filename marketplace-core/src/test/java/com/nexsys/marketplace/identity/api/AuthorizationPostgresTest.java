package com.nexsys.marketplace.identity.api;

import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-13 sobre PostgreSQL real: {@code access_policy} bajo RLS (un tenant no ve ni escribe las politicas
 * de otro), la politica con condicion por atributo evaluada contra la base, y la auditoria del intento
 * denegado en {@code audit_event} con {@code correlation_id} de texto (no UUID) y detalle {@code jsonb}.
 */
@AutoConfigureMockMvc
@Import({TestAuthConfiguration.class, AuthorizationApiTest.ProbeConfiguration.class})
class AuthorizationPostgresTest extends AbstractPostgresTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @BeforeEach
    void limpiarPartners() {
        AuthorizationApiTest.PARTNER_BY_SUBJECT.clear();
    }

    @Test
    void rls_aisla_las_politicas_de_acceso_entre_tenants() throws Exception {
        UUID a = crearTenant("ACL");
        UUID b = crearTenant("ACL");
        TestAuth.Actor adminA = testAuth.newActor(a, "ADMIN");
        testAuth.newActor(b, "ADMIN");

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica("role:RESELLER", "discount", "approve", "ALLOW",
                                "{\"type\":\"attrEquals\",\"left\":\"actor.partnerId\",\"right\":\"resource.partnerId\"}")))
                .andExpect(status().isCreated());

        assertThat(contarEnTenant(a, "select count(*) from access_policy where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contarEnTenant(b, "select count(*) from access_policy where tenant_id = ?", a)).isZero();
        assertThat(contarEnTenant(b, "select count(*) from access_policy where tenant_id = ?", b)).isZero();

        // Escritura cruzada: el WITH CHECK de la politica RLS la rechaza aunque el INSERT traiga tenant_id de A.
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("""
                    INSERT INTO access_policy (id, tenant_id, subject, resource, action, effect, priority)
                    VALUES (?, ?, 'role:ADMIN', 'order', 'read', 'ALLOW', 100)
                    """, UUID.randomUUID(), a);
        })).isInstanceOf(DataAccessException.class);
    }

    @Test
    void el_reseller_a_no_aprueba_el_descuento_de_b_y_el_intento_queda_auditado_en_jsonb() throws Exception {
        UUID tenant = crearTenant("ACL");
        TestAuth.Actor admin = testAuth.newActor(tenant, "ADMIN");
        TestAuth.Actor resellerA = testAuth.newActor(tenant, "RESELLER");
        TestAuth.Actor resellerB = testAuth.newActor(tenant, "RESELLER");
        AuthorizationApiTest.PARTNER_BY_SUBJECT.put(resellerA.subject(), "P-A");
        AuthorizationApiTest.PARTNER_BY_SUBJECT.put(resellerB.subject(), "P-B");

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica("role:RESELLER", "discount", "approve", "ALLOW",
                                "{\"type\":\"attrEquals\",\"left\":\"actor.partnerId\",\"right\":\"resource.partnerId\"}")))
                .andExpect(status().isCreated());

        String correlationId = "corr-wf13-" + UUID.randomUUID().toString().substring(0, 8);
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", resellerA.bearer())
                        .header("X-Correlation-Id", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-B\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"))
                .andExpect(jsonPath("$.correlationId").value(correlationId));

        Map<String, Object> audit = consultarAuditoriaDenegada(tenant);
        assertThat(audit.get("action")).isEqualTo("AuthorizationDenied");
        assertThat(audit.get("resource_type")).isEqualTo("AccessCheck");
        assertThat(audit.get("actor_id")).isEqualTo(resellerA.userId());
        // correlation_id es texto de 64: guarda el X-Correlation-Id real, no solo UUID.
        assertThat(audit.get("correlation_id")).isEqualTo(correlationId);
        assertThat(audit.get("reason")).isEqualTo("NO_POLICY");
        assertThat(audit.get("action_name")).isEqualTo("discount:approve");

        // La politica con condicion si permite al reseller sobre su propio partner.
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", resellerA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-A\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", resellerB.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-B\"}"))
                .andExpect(status().isOk());
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private int contarEnTenant(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }

    private Map<String, Object> consultarAuditoriaDenegada(UUID tenantId) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForMap("""
                    select action, resource_type, actor_id, correlation_id,
                           after_json ->> 'reason' as reason,
                           after_json ->> 'resource' || ':' || (after_json ->> 'action') as action_name
                    from audit_event
                    where tenant_id = ? and action = 'AuthorizationDenied'
                    order by occurred_at desc limit 1
                    """, tenantId);
        });
    }

    private static String politica(String subject, String resource, String action, String effect, String condition) {
        return """
                {"subject":"%s","resource":"%s","action":"%s","effect":"%s","priority":100,"condition":%s}
                """.formatted(subject, resource, action, effect, condition);
    }
}

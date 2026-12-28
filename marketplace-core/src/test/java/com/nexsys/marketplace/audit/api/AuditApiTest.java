package com.nexsys.marketplace.audit.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-14 sobre H2: cadena de auditoria encadenada en los comandos reales ({@code @Audited}),
 * {@code POST /api/v1/audit/verify}, {@code GET /api/v1/audit-events} con filtros y paginacion, y
 * deteccion de un evento alterado. La concurrencia, los triggers append-only/monotonicos y la RLS se
 * prueban en {@code AuditChainPostgresTest}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class AuditApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void invitar_un_usuario_deja_un_evento_encadenado_y_la_verificacion_es_valida() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String correlationId = "corr-audit-" + UUID.randomUUID().toString().substring(0, 8);

        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", admin.bearer())
                        .header("X-Correlation-Id", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"auditado@test.local\",\"displayName\":\"Auditado\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String userId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        long total = totalEventos(tenant);

        // El alta del actor de prueba ya dejo sus propios eventos (UserInvited, RoleAssigned): la cadena
        // encadena unos con otros y el del usuario nuevo es el ultimo.
        mockMvc.perform(get("/api/v1/audit-events").param("resourceType", "UserAccount").param("resourceId", userId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("UserInvited"))
                .andExpect(jsonPath("$.content[0].sequence").value(total))
                .andExpect(jsonPath("$.content[0].actorId").value(admin.userId().toString()))
                .andExpect(jsonPath("$.content[0].correlationId").value(correlationId))
                .andExpect(jsonPath("$.content[0].hash").isNotEmpty())
                .andExpect(jsonPath("$.content[0].previousHash").isNotEmpty())
                .andExpect(jsonPath("$.content[0].after.email").value("auditado@test.local"))
                .andExpect(jsonPath("$.content[0].after.status").value("INVITED"));

        mockMvc.perform(post("/api/v1/audit/verify").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.events").value(total))
                .andExpect(jsonPath("$.lastSequence").value(total))
                .andExpect(jsonPath("$.headSequence").value(total))
                .andExpect(jsonPath("$.reason").value("OK"));
    }

    @Test
    void la_auditoria_exige_admin_y_la_politica_de_auditoria() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");

        mockMvc.perform(get("/api/v1/audit-events").header("Authorization", sales.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(post("/api/v1/audit/verify").header("Authorization", sales.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"role:ADMIN\",\"resource\":\"audit\",\"action\":\"verify\",\"effect\":\"DENY\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/audit/verify").header("Authorization", admin.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));
        // La consulta no queda afectada por el DENY de verify.
        mockMvc.perform(get("/api/v1/audit-events").header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
    }

    @Test
    void un_evento_alterado_en_la_base_rompe_la_verificacion_en_su_secuencia() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/users")
                            .header("Authorization", admin.bearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"u" + i + "@test.local\",\"displayName\":\"U" + i + "\"}"))
                    .andExpect(status().isCreated());
        }
        long total = totalEventos(tenant);
        mockMvc.perform(post("/api/v1/audit/verify").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.events").value(total));

        // En H2 no existe el trigger append-only: un UPDATE directo imita a alguien con privilegios de DBA.
        jdbc.update("update audit_event set action = 'Manipulado' where tenant_id = ? and sequence = ?", tenant, total);

        mockMvc.perform(post("/api/v1/audit/verify").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.reason").value("HASH_MISMATCH"))
                .andExpect(jsonPath("$.brokenSequence").value(total))
                .andExpect(jsonPath("$.events").value(total - 1));
    }

    @Test
    void confirmar_una_orden_deja_evento_con_estado_actor_y_correlation_para_reconstruirla() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        // WF-27: confirmar exige partner con riesgo NORMAL y linea de credito en COP que cubra el total.
        UUID partner = UUID.randomUUID();
        jdbc.update("insert into partner (id, tenant_id, code, legal_name, type, tier, status, credit_limit, "
                        + "credit_currency, payment_terms, risk_status, created_at, version) "
                        + "values (?, ?, 'AUD', 'Partner auditoria', 'RESELLER', 'GOLD', 'ACTIVE', 1000000, 'COP', 0, "
                        + "'NORMAL', current_timestamp, 0)",
                partner, tenant);
        jdbc.update("insert into credit_account (id, tenant_id, partner_id, currency, limit_amount, reserved_amount, "
                        + "consumed_amount, version, created_at, updated_at) "
                        + "values (?, ?, ?, 'COP', 1000000, 0, 0, 0, current_timestamp, current_timestamp)",
                UUID.randomUUID(), tenant, partner);

        MvcResult created = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", sales.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":1,
                                "unitPrice":100000,"discountAmount":0,"taxAmount":0,"termMonths":12}]}
                                """.formatted(partner, UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andReturn();
        String orderId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        String correlationId = "corr-order-" + UUID.randomUUID().toString().substring(0, 8);

        mockMvc.perform(post("/api/v1/orders/{id}/confirm", UUID.fromString(orderId))
                        .header("Authorization", sales.bearer())
                        .header("X-Correlation-Id", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"backorderAuthorized\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // El rol SALES confirma ordenes pero no lee la auditoria (audit:read es de ADMIN).
        mockMvc.perform(get("/api/v1/audit-events")
                        .param("resourceType", "SalesOrder").param("resourceId", orderId)
                        .header("Authorization", sales.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/audit-events")
                        .param("resourceType", "SalesOrder").param("resourceId", orderId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("OrderConfirmed"))
                .andExpect(jsonPath("$.content[0].resourceId").value(orderId))
                .andExpect(jsonPath("$.content[0].actorId").value(sales.userId().toString()))
                .andExpect(jsonPath("$.content[0].correlationId").value(correlationId))
                .andExpect(jsonPath("$.content[0].after.id").value(orderId))
                .andExpect(jsonPath("$.content[0].after.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.content[0].after.currency").value("COP"))
                .andExpect(jsonPath("$.content[0].hash").isNotEmpty());

        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'OrderConfirmed'", Integer.class, tenant))
                .isEqualTo(1);
    }

    @Test
    void la_consulta_pagina_y_rechaza_tamanos_fuera_de_rango() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/users")
                            .header("Authorization", admin.bearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"p" + i + "@test.local\",\"displayName\":\"P" + i + "\"}"))
                    .andExpect(status().isCreated());
        }

        long total = totalEventos(tenant);
        long pages = (total + 1) / 2;
        mockMvc.perform(get("/api/v1/audit-events").param("size", "2").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(total))
                .andExpect(jsonPath("$.totalPages").value(pages))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false));

        mockMvc.perform(get("/api/v1/audit-events").param("size", "201").header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(get("/api/v1/audit-events").param("page", "-1").header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest());
    }

    private long totalEventos(UUID tenant) {
        Long total = jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and sequence is not null", Long.class, tenant);
        return total == null ? 0L : total;
    }
}

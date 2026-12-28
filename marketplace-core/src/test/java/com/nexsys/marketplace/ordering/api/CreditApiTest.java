package com.nexsys.marketplace.ordering.api;

import com.fasterxml.jackson.databind.JsonNode;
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
 * WF-27 sobre H2: linea de credito por partner y moneda, confirmacion que excede el cupo con rollback
 * completo (la orden sigue DRAFT, sin reserva ni OrderConfirmed; el rechazo deja CreditLimitExceeded en
 * el outbox), partner bloqueado, moneda distinta y cancelacion que devuelve el cupo.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class CreditApiTest extends AbstractH2Test {

    private static final UUID SKU = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void cupo_insuficiente_es_409_con_rollback_y_cancelar_libera() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        UUID partner = sembrarPartner(tenant, "NORMAL", null);

        // Linea de credito de 1.000.000: no alcanza para la orden de 7.990.000.
        mockMvc.perform(post("/api/v1/partners/{id}/credit", partner).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"COP\",\"limitAmount\":1000000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.limitAmount").value(1000000.0))
                .andExpect(jsonPath("$.availableAmount").value(1000000.0));

        String orderId = crearOrden(tenant, partner, "COP");

        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId).header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"backorderAuthorized\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CREDIT_LIMIT_EXCEEDED"));

        // Rollback completo: la orden sigue DRAFT con su unica fila de historial, sin reserva ni OrderConfirmed.
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", sales.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.creditStatus").value("PENDING"))
                .andExpect(jsonPath("$.history.length()").value(1))
                .andExpect(jsonPath("$.lines[0].status").value("OPEN"));
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderConfirmed'",
                UUID.fromString(orderId))).isZero();
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'CreditLimitExceeded'",
                partner)).isEqualTo(1);
        assertThat(cupo(tenant, partner, "reserved_amount")).isEqualByComparingTo("0");

        // Sube el limite: el mismo confirm (reintento) ahora pasa y reserva el cupo.
        mockMvc.perform(post("/api/v1/partners/{id}/credit", partner).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"COP\",\"limitAmount\":100000000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.limitAmount").value(1.0E+8))
                .andExpect(jsonPath("$.availableAmount").value(1.0E+8));

        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId).header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"backorderAuthorized\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.creditStatus").value("APPROVED"));
        assertThat(cupo(tenant, partner, "reserved_amount")).isEqualByComparingTo("7990000");
        assertThat(cupo(tenant, partner, "consumed_amount")).isEqualByComparingTo("0");

        // GET de la linea: disponible = limite - reservado.
        mockMvc.perform(get("/api/v1/partners/{id}/credit", partner).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reservedAmount").value(7990000.0))
                .andExpect(jsonPath("$[0].availableAmount").value(92010000.0));

        // Cancelar libera el cupo reservado por la orden.
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderId).header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"desiste\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(cupo(tenant, partner, "reserved_amount")).isEqualByComparingTo("0");
        assertThat(cupo(tenant, partner, "consumed_amount")).isEqualByComparingTo("0");
    }

    @Test
    void partner_bloqueado_es_409_sin_cupo_y_moneda_distinta_es_422() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        UUID blocked = sembrarPartner(tenant, "BLOCKED", "COP");
        abrirLinea(admin, blocked, "COP", "100000000");
        String orderBlocked = crearOrden(tenant, blocked, "COP");

        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderBlocked).header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"backorderAuthorized\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTNER_BLOCKED"));
        assertThat(cupo(tenant, blocked, "reserved_amount")).isEqualByComparingTo("0");

        // Partner sano con linea solo en COP: una orden en USD responde 422 CREDIT_CURRENCY_MISMATCH.
        UUID normal = sembrarPartner(tenant, "NORMAL", "COP");
        abrirLinea(admin, normal, "COP", "100000000");
        String orderUsd = crearOrden(tenant, normal, "USD");
        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderUsd).header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"backorderAuthorized\":true}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CREDIT_CURRENCY_MISMATCH"));
    }

    private void abrirLinea(TestAuth.Actor admin, UUID partner, String currency, String limit) throws Exception {
        mockMvc.perform(post("/api/v1/partners/{id}/credit", partner).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"" + currency + "\",\"limitAmount\":" + limit + "}"))
                .andExpect(status().isCreated());
    }

    private String crearOrden(UUID tenant, UUID partner, String currency) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", testAuth.actorFor(tenant, "SALES").bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","currency":"%s","lines":[{"skuId":"%s","quantity":2,
                                "unitPrice":4250000,"discountAmount":510000,"taxAmount":0,"termMonths":12}]}
                                """.formatted(partner, currency, SKU)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode order = json.readTree(result.getResponse().getContentAsString());
        return order.path("id").asText();
    }

    private UUID sembrarPartner(UUID tenant, String riskStatus, String codeSuffix) {
        UUID partner = UUID.randomUUID();
        jdbc.update("insert into partner (id, tenant_id, code, legal_name, type, tier, status, credit_limit, "
                        + "credit_currency, payment_terms, risk_status, created_at, version) "
                        + "values (?, ?, ?, 'Partner credito', 'RESELLER', 'GOLD', ?, 0, 'COP', 0, ?, current_timestamp, 0)",
                partner, tenant, "CR-" + partner.toString().substring(0, 6), "BLOCKED".equals(riskStatus) ? "BLOCKED" : "ACTIVE",
                riskStatus);
        return partner;
    }

    private java.math.BigDecimal cupo(UUID tenant, UUID partner, String column) {
        return jdbc.queryForObject("select " + column + " from credit_account where tenant_id = ? and partner_id = ? "
                + "and currency = 'COP'", java.math.BigDecimal.class, tenant, partner);
    }

    private int contar(String sql, Object... args) {
        Integer count = jdbc.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}

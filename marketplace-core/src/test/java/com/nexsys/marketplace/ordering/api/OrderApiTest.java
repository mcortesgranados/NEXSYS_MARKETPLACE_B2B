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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-26 y WF-29 sobre H2 (sin RLS ni concurrencia real): contrato HTTP de la orden, maquina de estados e
 * idempotencia del borde. El aislamiento, la concurrencia y la purga se prueban en PostgreSQL
 * ({@code OrderPostgresTest}). Desde WF-12 cada solicitud viaja con un JWT real emitido por
 * {@link TestAuth} (tenant en {@code tid}, actor en {@code sub}); ya no hay cabeceras de sustitucion.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class OrderApiTest extends AbstractH2Test {

    private static final UUID PARTNER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID SKU = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void crear_orden_sin_idempotency_key_es_400_del_catalogo() throws Exception {
        UUID tenant = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", testAuth.actorFor(tenant).bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(PARTNER, SKU, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void crear_orden_con_clave_de_formato_invalido_es_400() throws Exception {
        UUID tenant = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", testAuth.actorFor(tenant).bearer())
                        .header(IdempotencyService.HEADER, "corta")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(PARTNER, SKU, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void crear_orden_devuelve_201_draft_con_totales_congelados_lineas_e_historial() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant);

        MvcResult result = crearOrden(tenant, clave(), body(PARTNER, SKU, 2))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.creditStatus").value("PENDING"))
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.lines[0].status").value("OPEN"))
                .andExpect(jsonPath("$.history[0].toStatus").value("DRAFT"))
                .andExpect(jsonPath("$.history[0].actorId").value(actor.userId().toString()))
                .andReturn();

        JsonNode order = json.readTree(result.getResponse().getContentAsString());
        assertThat(order.path("subtotal").decimalValue()).isEqualByComparingTo(new BigDecimal("8500000"));
        assertThat(order.path("discountTotal").decimalValue()).isEqualByComparingTo(new BigDecimal("510000"));
        assertThat(order.path("taxTotal").decimalValue()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(order.path("total").decimalValue()).isEqualByComparingTo(new BigDecimal("7990000"));
        assertThat(order.path("lines")).hasSize(1);

        UUID orderId = UUID.fromString(order.path("id").asText());
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", actor.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId.toString()))
                .andExpect(jsonPath("$.lines[0].quantity").value(2));
    }

    @Test
    void repetir_el_post_con_la_misma_clave_y_el_mismo_cuerpo_reproduce_la_respuesta_sin_duplicar_la_orden() throws Exception {
        UUID tenant = UUID.randomUUID();
        String key = clave();
        MvcResult first = crearOrden(tenant, key, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated())
                .andReturn();
        String firstBody = first.getResponse().getContentAsString();
        String orderId = json.readTree(firstBody).path("id").asText();

        // Mismo contenido con otro formato y otro orden de claves: es la misma huella.
        String reformatted = """
                {
                  "lines": [ { "termMonths": 12, "taxAmount": 0, "discountAmount": 510000, "unitPrice": 4250000, "quantity": 2, "skuId": "%s" } ],
                  "currency": "COP",
                  "partnerId": "%s"
                }
                """.formatted(SKU, PARTNER);
        MvcResult replay = crearOrden(tenant, key, reformatted)
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyService.REPLAYED_HEADER, "true"))
                .andExpect(header().exists(com.nexsys.marketplace.shared.api.CorrelationId.HEADER))
                .andExpect(jsonPath("$.id").value(orderId))
                .andReturn();

        assertThat(json.readTree(replay.getResponse().getContentAsString())).isEqualTo(json.readTree(firstBody));
        assertThat(contar("select count(*) from sales_order where tenant_id = ?", tenant)).isEqualTo(1);
        assertThat(contar("select count(*) from outbox_event where tenant_id = ? and event_type = 'OrderDraftCreated'", tenant))
                .isEqualTo(1);
    }

    @Test
    void la_misma_clave_con_otro_cuerpo_es_422_sin_crear_otra_orden() throws Exception {
        UUID tenant = UUID.randomUUID();
        String key = clave();
        String orderId = json.readTree(crearOrden(tenant, key, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();

        crearOrden(tenant, key, body(PARTNER, SKU, 3))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
                .andExpect(jsonPath("$.status").value(422));

        assertThat(contar("select count(*) from sales_order where tenant_id = ?", tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from idempotency_record where tenant_id = ? and \"key\" = ?",
                String.class, tenant, key)).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select operation from idempotency_record where tenant_id = ? and \"key\" = ?",
                String.class, tenant, key)).isEqualTo("POST /api/v1/orders");
        assertThat(jdbc.queryForObject("select response_status from idempotency_record where tenant_id = ? and \"key\" = ?",
                Integer.class, tenant, key)).isEqualTo(201);
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", testAuth.actorFor(tenant).bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].quantity").value(2));
    }

    @Test
    void la_misma_clave_en_otro_tenant_es_una_orden_nueva() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        String key = clave();
        String orderA = json.readTree(crearOrden(tenantA, key, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();

        String orderB = json.readTree(crearOrden(tenantB, key, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER))
                .andReturn().getResponse().getContentAsString()).path("id").asText();

        assertThat(orderB).isNotEqualTo(orderA);
        assertThat(contar("select count(*) from sales_order where tenant_id = ?", tenantA)).isEqualTo(1);
        assertThat(contar("select count(*) from sales_order where tenant_id = ?", tenantB)).isEqualTo(1);
    }

    @Test
    void confirmar_pasa_por_validacion_registra_historial_con_actor_y_emite_order_confirmed() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant);
        String orderId = crearBorrador(tenant);
        sembrarStock(tenant);

        MvcResult result = mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Credito y reserva verificados\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.creditStatus").value("APPROVED"))
                .andExpect(jsonPath("$.lines[0].status").value("HELD"))
                .andExpect(jsonPath("$.lines[0].reservationId").isNotEmpty())
                .andExpect(jsonPath("$.history.length()").value(3))
                .andExpect(jsonPath("$.history[1].fromStatus").value("DRAFT"))
                .andExpect(jsonPath("$.history[1].toStatus").value("PENDING_VALIDATION"))
                .andExpect(jsonPath("$.history[2].fromStatus").value("PENDING_VALIDATION"))
                .andExpect(jsonPath("$.history[2].toStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.history[2].actorId").value(actor.userId().toString()))
                .andExpect(jsonPath("$.history[2].reason").value("Credito y reserva verificados"))
                .andReturn();
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);

        assertThat(contar("select count(*) from order_status_history where order_id = ? and actor_id = ?",
                UUID.fromString(orderId), actor.userId())).isEqualTo(3);
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderConfirmed'",
                UUID.fromString(orderId))).isEqualTo(1);
    }

    @Test
    void confirmar_una_orden_ya_confirmada_es_409_sin_cambiar_estado_ni_duplicar_evento() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant);
        String orderId = crearBorrador(tenant);
        confirmar(tenant, orderId).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                        .header("Authorization", actor.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", actor.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.history.length()").value(3));
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderConfirmed'",
                UUID.fromString(orderId))).isEqualTo(1);
    }

    @Test
    void cancelar_una_orden_confirmada_libera_reservas_y_emite_inventory_released() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant);
        String orderId = crearBorrador(tenant);
        confirmar(tenant, orderId).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"El cliente desiste\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.creditStatus").value("RELEASED"))
                .andExpect(jsonPath("$.lines[0].status").value("RELEASED"))
                .andExpect(jsonPath("$.history.length()").value(4))
                .andExpect(jsonPath("$.history[3].toStatus").value("CANCELLED"));

        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderCancelled'",
                UUID.fromString(orderId))).isEqualTo(1);
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'InventoryReleased'",
                UUID.fromString(orderId))).isEqualTo(1);
        String payload = jdbc.queryForObject(
                "select payload from outbox_event where aggregate_id = ? and event_type = 'InventoryReleased'",
                String.class, UUID.fromString(orderId));
        assertThat(payload).contains("ORDER_CANCELLED");

        // Una orden cancelada ya no vuelve a moverse: confirmar o cancelar otra vez es transicion ilegal.
        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                        .header("Authorization", actor.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderId)
                        .header("Authorization", actor.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    void un_error_del_caso_de_uso_no_guarda_registro_de_idempotencia_y_la_clave_sirve_para_reintentar() throws Exception {
        UUID tenant = UUID.randomUUID();
        String key = clave();

        crearOrden(tenant, key, "{\"partnerId\":\"" + PARTNER + "\",\"currency\":\"COP\",\"lines\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(contar("select count(*) from idempotency_record where tenant_id = ? and \"key\" = ?", tenant, key))
                .isZero();

        crearOrden(tenant, key, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER));
        assertThat(jdbc.queryForObject("select status from idempotency_record where tenant_id = ? and \"key\" = ?",
                String.class, tenant, key)).isEqualTo("COMPLETED");
    }

    @Test
    void un_cuerpo_invalido_es_400_validation_failed() throws Exception {
        crearOrden(UUID.randomUUID(), clave(),
                "{\"partnerId\":\"" + PARTNER + "\",\"currency\":\"COP\",\"lines\":[{\"skuId\":\"" + SKU
                        + "\",\"quantity\":0,\"unitPrice\":10}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void una_orden_inexistente_es_404_en_consulta_confirmacion_y_cancelacion() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant);
        UUID inexistente = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/orders/{id}", inexistente).header("Authorization", actor.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/v1/orders/{id}/confirm", inexistente).header("Authorization", actor.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", inexistente).header("Authorization", actor.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void sin_token_la_api_de_ordenes_es_401() throws Exception {
        mockMvc.perform(get("/api/v1/orders/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void listar_ordenes_pagina_filtra_por_estado_y_aisla_por_tenant() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID otro = UUID.randomUUID();
        String primera = crearBorrador(tenant);
        Thread.sleep(5);
        String segunda = crearBorrador(tenant);
        confirmar(tenant, segunda).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders").param("page", "0").param("size", "1")
                        .header("Authorization", testAuth.actorFor(tenant).bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(segunda))
                .andExpect(jsonPath("$.items[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.items[0].creditStatus").value("APPROVED"))
                .andExpect(jsonPath("$.items[0].currency").value("COP"));

        mockMvc.perform(get("/api/v1/orders").param("status", "DRAFT")
                        .header("Authorization", testAuth.actorFor(tenant).bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(primera))
                .andExpect(jsonPath("$.items[0].status").value("DRAFT"));

        mockMvc.perform(get("/api/v1/orders").param("page", "1").param("size", "1")
                        .header("Authorization", testAuth.actorFor(tenant).bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(primera));

        mockMvc.perform(get("/api/v1/orders").header("Authorization", testAuth.actorFor(otro).bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));

        mockMvc.perform(get("/api/v1/orders").param("status", "INVENTADO")
                        .header("Authorization", testAuth.actorFor(tenant).bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private String crearBorrador(UUID tenant) throws Exception {
        MvcResult result = crearOrden(tenant, clave(), body(partnerDe(tenant), SKU, 2))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    /** E6: confirmar exige ATP real; se siembra un nodo y stock de sobra para el SKU de la prueba. */
    private void sembrarStock(UUID tenant) {
        sembrarCredito(tenant);
        Integer nodes = jdbc.queryForObject("select count(*) from inventory_node where tenant_id = ?", Integer.class,
                tenant);
        if (nodes != null && nodes > 0) {
            return;
        }
        UUID node = UUID.randomUUID();
        jdbc.update("insert into inventory_node (id, tenant_id, code, name, type, priority, status, created_at) "
                + "values (?, ?, 'TEST', 'Nodo test', 'WAREHOUSE', 1, 'ACTIVE', current_timestamp)", node, tenant);
        jdbc.update("insert into stock_item (id, tenant_id, node_id, sku_id, on_hand, reserved, allocated, "
                + "safety_stock, version, updated_at) values (?, ?, ?, ?, 1000, 0, 0, 0, 0, current_timestamp)",
                UUID.randomUUID(), tenant, node, SKU);
    }

    /**
     * WF-27: confirmar reserva cupo real sobre {@code credit_account}; se siembra el partner con riesgo
     * NORMAL y una linea en COP de sobra para el total de la prueba (7.990.000).
     */
    private void sembrarCredito(UUID tenant) {
        UUID partner = partnerDe(tenant);
        Integer partners = jdbc.queryForObject("select count(*) from partner where tenant_id = ? and id = ?",
                Integer.class, tenant, partner);
        if (partners == null || partners == 0) {
            jdbc.update("insert into partner (id, tenant_id, code, legal_name, type, tier, status, credit_limit, "
                            + "credit_currency, payment_terms, risk_status, created_at, version) "
                            + "values (?, ?, 'TEST', 'Partner test', 'RESELLER', 'GOLD', 'ACTIVE', 100000000, 'COP', 0, "
                            + "'NORMAL', current_timestamp, 0)",
                    partner, tenant);
        }
        Integer accounts = jdbc.queryForObject(
                "select count(*) from credit_account where tenant_id = ? and partner_id = ? and currency = 'COP'",
                Integer.class, tenant, partner);
        if (accounts != null && accounts > 0) {
            return;
        }
        jdbc.update("insert into credit_account (id, tenant_id, partner_id, currency, limit_amount, reserved_amount, "
                        + "consumed_amount, version, created_at, updated_at) "
                        + "values (?, ?, ?, 'COP', 100000000, 0, 0, 0, current_timestamp, current_timestamp)",
                UUID.randomUUID(), tenant, partner);
    }

    /**
     * El id de partner es clave primaria global: cada tenant de prueba usa su propio partner derivado del
     * tenant para que la siembra de credito no choque con la fila de otro test.
     */
    private static UUID partnerDe(UUID tenant) {
        return UUID.nameUUIDFromBytes(("partner-" + tenant).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private org.springframework.test.web.servlet.ResultActions confirmar(UUID tenant, String orderId) throws Exception {
        sembrarStock(tenant);
        return mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                .header("Authorization", testAuth.actorFor(tenant).bearer()));
    }

    private org.springframework.test.web.servlet.ResultActions crearOrden(UUID tenant, String key, String body)
            throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/v1/orders")
                .header("Authorization", testAuth.actorFor(tenant).bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (key != null) {
            builder.header(IdempotencyService.HEADER, key);
        }
        return mockMvc.perform(builder);
    }

    private static String clave() {
        return UUID.randomUUID().toString();
    }

    private static String body(UUID partnerId, UUID skuId, int quantity) {
        return """
                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":%d,"unitPrice":4250000,"discountAmount":510000,"taxAmount":0,"termMonths":12}]}
                """.formatted(partnerId, skuId, quantity);
    }

    private int contar(String sql, Object... args) {
        Integer count = jdbc.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}

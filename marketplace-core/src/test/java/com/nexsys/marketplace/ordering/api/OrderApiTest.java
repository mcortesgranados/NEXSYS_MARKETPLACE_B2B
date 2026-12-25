package com.nexsys.marketplace.ordering.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.support.TestTenancyConfiguration;
import com.nexsys.marketplace.support.TestTenantFilter;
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
 * ({@code OrderPostgresTest}).
 */
@AutoConfigureMockMvc
@Import(TestTenancyConfiguration.class)
class OrderApiTest extends AbstractH2Test {

    private static final UUID PARTNER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID SKU = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID ACTOR = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void crear_orden_sin_idempotency_key_es_400_del_catalogo() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .header(TestTenantFilter.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(PARTNER, SKU, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void crear_orden_con_clave_de_formato_invalido_es_400() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .header(TestTenantFilter.HEADER, UUID.randomUUID().toString())
                        .header(IdempotencyService.HEADER, "corta")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(PARTNER, SKU, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void crear_orden_devuelve_201_draft_con_totales_congelados_lineas_e_historial() throws Exception {
        UUID tenant = UUID.randomUUID();

        MvcResult result = crearOrden(tenant, clave(), ACTOR, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.creditStatus").value("PENDING"))
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.lines[0].status").value("OPEN"))
                .andExpect(jsonPath("$.history[0].toStatus").value("DRAFT"))
                .andExpect(jsonPath("$.history[0].actorId").value(ACTOR.toString()))
                .andReturn();

        JsonNode order = json.readTree(result.getResponse().getContentAsString());
        assertThat(order.path("subtotal").decimalValue()).isEqualByComparingTo(new BigDecimal("8500000"));
        assertThat(order.path("discountTotal").decimalValue()).isEqualByComparingTo(new BigDecimal("510000"));
        assertThat(order.path("taxTotal").decimalValue()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(order.path("total").decimalValue()).isEqualByComparingTo(new BigDecimal("7990000"));
        assertThat(order.path("lines")).hasSize(1);

        UUID orderId = UUID.fromString(order.path("id").asText());
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId.toString()))
                .andExpect(jsonPath("$.lines[0].quantity").value(2));
    }

    @Test
    void repetir_el_post_con_la_misma_clave_y_el_mismo_cuerpo_reproduce_la_respuesta_sin_duplicar_la_orden() throws Exception {
        UUID tenant = UUID.randomUUID();
        String key = clave();
        MvcResult first = crearOrden(tenant, key, ACTOR, body(PARTNER, SKU, 2))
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
        MvcResult replay = crearOrden(tenant, key, ACTOR, reformatted)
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
        String orderId = json.readTree(crearOrden(tenant, key, ACTOR, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();

        crearOrden(tenant, key, ACTOR, body(PARTNER, SKU, 3))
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
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].quantity").value(2));
    }

    @Test
    void la_misma_clave_en_otro_tenant_es_una_orden_nueva() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        String key = clave();
        String orderA = json.readTree(crearOrden(tenantA, key, ACTOR, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();

        String orderB = json.readTree(crearOrden(tenantB, key, ACTOR, body(PARTNER, SKU, 2))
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
        String orderId = crearBorrador(tenant);

        MvcResult result = mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                        .header(TestTenantFilter.HEADER, tenant.toString())
                        .header(ActorId.HEADER, ACTOR.toString())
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
                .andExpect(jsonPath("$.history[2].actorId").value(ACTOR.toString()))
                .andExpect(jsonPath("$.history[2].reason").value("Credito y reserva verificados"))
                .andReturn();
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);

        assertThat(contar("select count(*) from order_status_history where order_id = ? and actor_id = ?",
                UUID.fromString(orderId), ACTOR)).isEqualTo(3);
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderConfirmed'",
                UUID.fromString(orderId))).isEqualTo(1);
    }

    @Test
    void confirmar_una_orden_ya_confirmada_es_409_sin_cambiar_estado_ni_duplicar_evento() throws Exception {
        UUID tenant = UUID.randomUUID();
        String orderId = crearBorrador(tenant);
        confirmar(tenant, orderId).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                        .header(TestTenantFilter.HEADER, tenant.toString())
                        .header(ActorId.HEADER, ACTOR.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.history.length()").value(3));
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderConfirmed'",
                UUID.fromString(orderId))).isEqualTo(1);
    }

    @Test
    void cancelar_una_orden_confirmada_libera_reservas_y_emite_inventory_released() throws Exception {
        UUID tenant = UUID.randomUUID();
        String orderId = crearBorrador(tenant);
        confirmar(tenant, orderId).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderId)
                        .header(TestTenantFilter.HEADER, tenant.toString())
                        .header(ActorId.HEADER, ACTOR.toString())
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
                        .header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderId)
                        .header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    void un_error_del_caso_de_uso_no_guarda_registro_de_idempotencia_y_la_clave_sirve_para_reintentar() throws Exception {
        UUID tenant = UUID.randomUUID();
        String key = clave();

        crearOrden(tenant, key, ACTOR, "{\"partnerId\":\"" + PARTNER + "\",\"currency\":\"COP\",\"lines\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(contar("select count(*) from idempotency_record where tenant_id = ? and \"key\" = ?", tenant, key))
                .isZero();

        crearOrden(tenant, key, ACTOR, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER));
        assertThat(jdbc.queryForObject("select status from idempotency_record where tenant_id = ? and \"key\" = ?",
                String.class, tenant, key)).isEqualTo("COMPLETED");
    }

    @Test
    void un_cuerpo_invalido_es_400_validation_failed() throws Exception {
        crearOrden(UUID.randomUUID(), clave(), ACTOR,
                "{\"partnerId\":\"" + PARTNER + "\",\"currency\":\"COP\",\"lines\":[{\"skuId\":\"" + SKU
                        + "\",\"quantity\":0,\"unitPrice\":10}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void una_orden_inexistente_es_404_en_consulta_confirmacion_y_cancelacion() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID inexistente = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/orders/{id}", inexistente).header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/v1/orders/{id}/confirm", inexistente).header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", inexistente).header(TestTenantFilter.HEADER, tenant.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    private String crearBorrador(UUID tenant) throws Exception {
        MvcResult result = crearOrden(tenant, clave(), ACTOR, body(PARTNER, SKU, 2))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private org.springframework.test.web.servlet.ResultActions confirmar(UUID tenant, String orderId) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                .header(TestTenantFilter.HEADER, tenant.toString())
                .header(ActorId.HEADER, ACTOR.toString()));
    }

    private org.springframework.test.web.servlet.ResultActions crearOrden(UUID tenant, String key, UUID actor, String body)
            throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/v1/orders")
                .header(TestTenantFilter.HEADER, tenant.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (key != null) {
            builder.header(IdempotencyService.HEADER, key);
        }
        if (actor != null) {
            builder.header(ActorId.HEADER, actor.toString());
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

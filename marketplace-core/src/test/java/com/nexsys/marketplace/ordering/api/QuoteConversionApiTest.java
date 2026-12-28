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

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-25 sobre H2: contrato HTTP de la conversion cotizacion -> orden. Cotizacion ACCEPTED con la clave
 * nueva crea la orden PENDING_VALIDATION con los totales congelados de la version; repetir con la misma
 * clave reproduce la orden (Idempotency-Replayed) y con otra clave responde 409 QUOTE_ALREADY_CONVERTED;
 * una cotizacion que no esta ACCEPTED es 409 QUOTE_NOT_ACCEPTED y sin Idempotency-Key es 400.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class QuoteConversionApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void convertir_version_aceptada_crea_orden_pending_validation_y_reproduce_con_la_misma_clave() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = UUID.randomUUID();
        UUID sku = UUID.randomUUID();
        String quoteId = cotizacionAceptada(tenant, admin, partner, sku);

        MvcResult result = mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", quoteId, 2)
                        .header("Authorization", admin.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER))
                .andExpect(jsonPath("$.status").value("PENDING_VALIDATION"))
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.quoteId").value(quoteId))
                .andExpect(jsonPath("$.quoteVersionId").isNotEmpty())
                .andExpect(jsonPath("$.partnerId").value(partner.toString()))
                .andExpect(jsonPath("$.creditStatus").value("PENDING"))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].skuId").value(sku.toString()))
                .andExpect(jsonPath("$.lines[0].quantity").value(2))
                .andExpect(jsonPath("$.lines[0].status").value("OPEN"))
                .andExpect(jsonPath("$.history[0].toStatus").value("DRAFT"))
                .andExpect(jsonPath("$.history[1].toStatus").value("PENDING_VALIDATION"))
                .andReturn();
        JsonNode order = json.readTree(result.getResponse().getContentAsString());
        UUID orderId = UUID.fromString(order.path("id").asText());
        assertThat(order.path("total").decimalValue()).isEqualByComparingTo(new BigDecimal("2000"));
        assertThat(order.path("subtotal").decimalValue()).isEqualByComparingTo(new BigDecimal("2000"));
        assertThat(order.path("lines").get(0).path("unitPrice").decimalValue()).isEqualByComparingTo(new BigDecimal("1000"));

        // La cotizacion queda CONVERTED y con su fila en quote_transition.
        mockMvc.perform(get("/api/v1/quotes/{id}", quoteId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONVERTED"));
        assertThat(jdbc.queryForObject(
                "select count(*) from quote_transition where quote_id = ? and to_status = 'CONVERTED'",
                Integer.class, UUID.fromString(quoteId))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'QuoteConverted'",
                Integer.class, UUID.fromString(quoteId))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderPlaced'",
                Integer.class, orderId)).isEqualTo(1);

        // Segunda conversion con otra clave: 409 QUOTE_ALREADY_CONVERTED (no se crea otra orden).
        mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", quoteId, 2)
                        .header("Authorization", admin.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_ALREADY_CONVERTED"));
        assertThat(jdbc.queryForObject("select count(*) from sales_order where quote_id = ?", Integer.class,
                UUID.fromString(quoteId))).isEqualTo(1);
    }

    @Test
    void repetir_con_la_misma_clave_reproduce_la_orden_sin_crear_otra() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String quoteId = cotizacionAceptada(tenant, admin, UUID.randomUUID(), UUID.randomUUID());
        String key = UUID.randomUUID().toString();

        MvcResult first = mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", quoteId, 2)
                        .header("Authorization", admin.bearer())
                        .header(IdempotencyService.HEADER, key))
                .andExpect(status().isCreated())
                .andReturn();
        UUID orderId = UUID.fromString(json.readTree(first.getResponse().getContentAsString()).path("id").asText());

        mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", quoteId, 2)
                        .header("Authorization", admin.bearer())
                        .header(IdempotencyService.HEADER, key))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyService.REPLAYED_HEADER, "true"))
                .andExpect(jsonPath("$.id").value(orderId.toString()));
        assertThat(jdbc.queryForObject("select count(*) from sales_order where quote_id = ?", Integer.class,
                UUID.fromString(quoteId))).isEqualTo(1);
    }

    @Test
    void sin_clave_es_400_y_version_no_aceptada_es_409_quote_not_accepted() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = UUID.randomUUID();
        UUID sku = UUID.randomUUID();
        String draftQuote = cotizacionBorrador(tenant, admin, partner, sku);

        mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", draftQuote, 1)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));

        mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", draftQuote, 1)
                        .header("Authorization", admin.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_NOT_ACCEPTED"));

        // Version inexistente: 404. Cotizacion de otro tenant: 404.
        mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", draftQuote, 9)
                        .header("Authorization", admin.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/quotes/{id}/versions/{n}/convert", UUID.randomUUID(), 1)
                        .header("Authorization", admin.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }

    /** Crea carrito con una linea (insertada por jdbc como en QuoteApiTest) y devuelve el id de la cotizacion DRAFT. */
    private String cotizacionBorrador(UUID tenant, TestAuth.Actor admin, UUID partner, UUID sku) throws Exception {
        MvcResult cart = mockMvc.perform(post("/api/v1/carts").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partner + "\",\"currency\":\"COP\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String cartId = json.readTree(cart.getResponse().getContentAsString()).path("id").asText();
        jdbc.update("""
                insert into cart_line (id, tenant_id, cart_id, sku_id, quantity, term_months, price_calculation_id,
                                       unit_price, final_price, price_valid_until, status, repriced, availability_atp,
                                       availability_observed_at, created_at)
                values (?, ?, ?, ?, 2, null, ?, 1000.0000, 2000.0000, timestampadd('HOUR', 24, current_timestamp),
                        'OK', false, 4, current_timestamp, current_timestamp)
                """, UUID.randomUUID(), tenant, UUID.fromString(cartId), sku, UUID.randomUUID());
        MvcResult quote = mockMvc.perform(post("/api/v1/quotes").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"cartId\":\"" + cartId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(quote.getResponse().getContentAsString()).path("id").asText();
    }

    /** Recorre DRAFT -> PENDING_APPROVAL -> APPROVED (v2) -> SENT -> ACCEPTED y devuelve el id. */
    private String cotizacionAceptada(UUID tenant, TestAuth.Actor admin, UUID partner, UUID sku) throws Exception {
        String quoteId = cotizacionBorrador(tenant, admin, partner, sku);
        mockMvc.perform(post("/api/v1/quotes/{id}/request-approval", quoteId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
        mockMvc.perform(post("/api/v1/quotes/{id}/approve", quoteId).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"margen ok\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.versionNumber").value(2));
        mockMvc.perform(post("/api/v1/quotes/{id}/send", quoteId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"));
        mockMvc.perform(post("/api/v1/quotes/{id}/accept", quoteId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.total").value("2000.0000"));
        return quoteId;
    }
}

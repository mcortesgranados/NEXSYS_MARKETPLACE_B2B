package com.nexsys.marketplace.ordering.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-23 sobre H2: contrato HTTP de la cotizacion versionada. Crear desde carrito devuelve ETag "1";
 * PUT y PATCH responden 405 (no existe endpoint que modifique una version); crear version nueva
 * devuelve ETag "2" y la version 1 conserva su total; GET de la version historica responde 200.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class QuoteApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void cotizacion_por_carrito_versiones_etag_y_405_en_put_patch() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = UUID.randomUUID();
        UUID sku = UUID.randomUUID();

        MvcResult cartResult = mockMvc.perform(post("/api/v1/carts").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partner + "\",\"currency\":\"COP\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String cartId = json.readTree(cartResult.getResponse().getContentAsString()).path("id").asText();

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
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.total").value("2000.0000"))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andReturn();
        String quoteId = json.readTree(quote.getResponse().getContentAsString()).path("id").asText();
        String hashV1 = json.readTree(quote.getResponse().getContentAsString()).path("snapshotHash").asText();
        assertThat(hashV1).hasSize(64);

        // No existe endpoint que modifique una version: 405.
        mockMvc.perform(put("/api/v1/quotes/{id}", quoteId).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(patch("/api/v1/quotes/{id}", quoteId).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());

        // Nueva version con otra cantidad: ETag "2", la v1 conserva total y hash.
        mockMvc.perform(post("/api/v1/quotes/{id}/versions", quoteId).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[{\"skuId\":\"" + sku + "\",\"quantity\":5}]}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.total").value("5000.0000"))
                .andExpect(jsonPath("$.currentVersion").value(2));

        mockMvc.perform(get("/api/v1/quotes/{id}/versions/1", quoteId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.versionStatus").value("SUPERSEDED"))
                .andExpect(jsonPath("$.total").value("2000.0000"))
                .andExpect(jsonPath("$.snapshotHash").value(hashV1));

        mockMvc.perform(get("/api/v1/quotes/{id}", quoteId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.total").value("5000.0000"))
                .andExpect(jsonPath("$.lines[0].quantity").value(5));

        // Listado (FE-04): mas recientes primero con la version vigente; filtro por estado y validacion de page.
        mockMvc.perform(get("/api/v1/quotes").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(quoteId))
                .andExpect(jsonPath("$.items[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.items[0].currentVersion").value(2))
                .andExpect(jsonPath("$.items[0].total").value("5000.0000"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/api/v1/quotes").param("status", "SENT").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mockMvc.perform(get("/api/v1/quotes").param("status", "NO_EXISTE").header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/quotes").param("size", "500").header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest());
    }
}

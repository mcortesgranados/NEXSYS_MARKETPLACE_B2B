package com.nexsys.marketplace.inventory.api;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E6 sobre H2: contrato HTTP de inventario y disponibilidad — nodo, entrada de stock, observacion de
 * disponibilidad, {@code GET /api/v1/availability/{skuId}} con {@code observedAt} y {@code source}
 * obligatorios ({@code 404} si no hay observacion), {@code 403} para VIEWER al escribir y {@code 401}
 * sin token.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class InventoryApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void nodo_entrada_observacion_y_disponibilidad_con_observed_at() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor viewer = testAuth.actorFor(tenant, "VIEWER");
        String sku = UUID.randomUUID().toString();

        MvcResult nodo = mockMvc.perform(post("/api/v1/inventory/nodes").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"bog\",\"name\":\"Bodega Bogotá\",\"type\":\"WAREHOUSE\",\"country\":\"CO\",\"priority\":10}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("BOG"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        String nodeId = json.readTree(nodo.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/inventory/stock/receive").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"" + nodeId + "\",\"skuId\":\"" + sku + "\",\"quantity\":5,\"reason\":\"OC-1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.onHand").value(5))
                .andExpect(jsonPath("$.atp").value(5));
        mockMvc.perform(post("/api/v1/inventory/stock/outbound").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"" + nodeId + "\",\"skuId\":\"" + sku + "\",\"quantity\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(1));
        mockMvc.perform(post("/api/v1/inventory/stock/adjust").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"" + nodeId + "\",\"skuId\":\"" + sku + "\",\"delta\":-2,\"reason\":\"merma\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        // Sin observacion no hay ATP: 404 (nunca ATP sin observedAt).
        mockMvc.perform(get("/api/v1/availability/{skuId}", sku).header("Authorization", viewer.bearer()))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/inventory/promises").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"" + nodeId + "\",\"skuId\":\"" + sku
                                + "\",\"atp\":1,\"leadTimeDays\":3,\"backorderAllowed\":true,\"source\":\"WMS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.atp").value(1))
                .andExpect(jsonPath("$.backorderAllowed").value(true))
                .andExpect(jsonPath("$.observedAt").isNotEmpty());

        mockMvc.perform(get("/api/v1/availability/{skuId}", sku).header("Authorization", viewer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.atp").value(1))
                .andExpect(jsonPath("$.leadTimeDays").value(3))
                .andExpect(jsonPath("$.source").value("WMS"))
                .andExpect(jsonPath("$.observedAt").isNotEmpty());

        // RBAC y autenticacion.
        mockMvc.perform(post("/api/v1/inventory/nodes").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"x\",\"name\":\"X\",\"type\":\"WAREHOUSE\",\"priority\":1}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/availability/{skuId}", sku)).andExpect(status().isUnauthorized());
    }
}

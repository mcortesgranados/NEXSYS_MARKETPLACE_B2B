package com.nexsys.marketplace.network.api;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-07 sobre H2: partners con perfil de credito, contactos, direcciones, bloqueo, cambio de limite y
 * clientes finales. Cubre los criterios del paquete: un partner de A no lista clientes finales de B
 * (404), {@code creditLimit < 0} → 422, {@code riskStatus = BLOCKED} deja {@code canOrder} en falso y
 * borrar el contacto no altera una orden ya emitida.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class PartnerApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void registra_partner_con_su_perfil_y_escribe_outbox_y_auditoria() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        mockMvc.perform(post("/api/v1/partners")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partner("RES-P1", "1000000", "COP", 30)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("RES-P1"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.riskStatus").value("NORMAL"))
                .andExpect(jsonPath("$.creditLimit").value(1000000.0))
                .andExpect(jsonPath("$.paymentTerms").value(30))
                .andExpect(jsonPath("$.canOrder").value(true));

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'PartnerRegistered'",
                Integer.class, tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'PartnerRegistered'",
                Integer.class, tenant)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/partners")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partner("RES-P1", "1000000", "COP", 30)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // creditLimit negativo -> 422 INVALID_CREDIT_LIMIT (el request lo deja pasar y lo rechaza el dominio).
        mockMvc.perform(post("/api/v1/partners")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partner("RES-NEG", "-1", "COP", 30)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_CREDIT_LIMIT"));
    }

    @Test
    void bloquea_cambia_limite_y_el_bloqueo_deja_can_order_en_falso() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String partnerId = crearPartner(admin, "RES-P2");

        mockMvc.perform(patch("/api/v1/partners/{id}/credit", partnerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"creditLimit\":2500000,\"creditCurrency\":\"USD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditLimit").value(2500000.0))
                .andExpect(jsonPath("$.creditCurrency").value("USD"))
                .andExpect(jsonPath("$.canOrder").value(true));
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'CreditLimitChanged'",
                Integer.class, tenant)).isEqualTo(1);

        mockMvc.perform(patch("/api/v1/partners/{id}/credit", partnerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"creditLimit\":-5,\"creditCurrency\":\"USD\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_CREDIT_LIMIT"));

        mockMvc.perform(post("/api/v1/partners/{id}/block", partnerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"mora mayor a 60 dias\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"))
                .andExpect(jsonPath("$.riskStatus").value("BLOCKED"))
                .andExpect(jsonPath("$.canOrder").value(false));
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'PartnerBlocked'",
                Integer.class, tenant)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/partners/{id}/block", partnerId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    void contactos_y_direcciones_borrar_contacto_no_altera_una_orden_ya_emitida() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        String partnerId = crearPartner(admin, "RES-P3");

        MvcResult contact = mockMvc.perform(post("/api/v1/partners/{id}/contacts", partnerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ana Finanzas\",\"email\":\"ana@res-p3.test\",\"phone\":\"3001234567\",\"role\":\"CFO\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("ana@res-p3.test"))
                .andReturn();
        String contactId = json.readTree(contact.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/partners/{id}/contacts", partnerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Otra\",\"email\":\"ANA@res-p3.test\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/partners/{id}/addresses", partnerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"FISCAL\",\"line1\":\"Calle 10 # 20-30\",\"city\":\"Bogota\",\"region\":\"Cundinamarca\",\"country\":\"CO\",\"postalCode\":\"110111\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("FISCAL"))
                .andExpect(jsonPath("$.country").value("CO"));

        // Una orden ya emitida del partner.
        MvcResult order = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", sales.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":1,
                                "unitPrice":100000,"discountAmount":0,"taxAmount":0,"termMonths":12}]}
                                """.formatted(partnerId, UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andReturn();
        String orderId = json.readTree(order.getResponse().getContentAsString()).path("id").asText();
        String orderBefore = order.getResponse().getContentAsString();

        mockMvc.perform(delete("/api/v1/partners/{id}/contacts/{contactId}", partnerId, contactId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isNoContent());

        // La orden emitida no cambia al borrar el contacto.
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", sales.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId))
                .andExpect(jsonPath("$.partnerId").value(partnerId))
                .andExpect(jsonPath("$.status").value("DRAFT"));
        assertThat(jdbc.queryForObject("select status from sales_order where id = ?", String.class, UUID.fromString(orderId)))
                .isEqualTo("DRAFT");
        assertThat(orderBefore).isNotBlank();
    }

    @Test
    void cliente_final_cuelga_de_un_reseller_del_tenant_y_otro_tenant_no_lo_ve() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        TestAuth.Actor adminA = testAuth.actorFor(tenantA, "ADMIN");
        TestAuth.Actor adminB = testAuth.actorFor(tenantB, "ADMIN");
        String resellerA = crearPartner(adminA, "RES-A");
        String resellerB = crearPartner(adminB, "RES-B");
        String varA = crearPartnerDeTipo(adminA, "VAR-A", "VAR");

        mockMvc.perform(post("/api/v1/end-customers")
                        .header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(endCustomer(resellerA, "Cliente Final Uno", "900111222")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.resellerId").value(resellerA));

        // Duplicado fiscal en el mismo reseller y tipo no RESELLER.
        mockMvc.perform(post("/api/v1/end-customers")
                        .header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(endCustomer(resellerA, "Cliente Final Dos", "900111222")))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/end-customers")
                        .header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(endCustomer(varA, "Cliente de un VAR", "900333444")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // El partner de B no lista los clientes finales de A (404) y A no ve el reseller de B.
        mockMvc.perform(get("/api/v1/end-customers").param("resellerId", resellerB).header("Authorization", adminA.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/api/v1/end-customers").param("resellerId", resellerA).header("Authorization", adminB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/end-customers").header("Authorization", adminB.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/end-customers").param("resellerId", resellerA).header("Authorization", adminA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].legalName").value("Cliente Final Uno"));
    }

    private String crearPartner(TestAuth.Actor actor, String code) throws Exception {
        return crearPartnerDeTipo(actor, code, "RESELLER");
    }

    private String crearPartnerDeTipo(TestAuth.Actor actor, String code, String type) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/partners")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","legalName":"Partner %s S.A.S.","type":"%s","tier":"GOLD",
                                 "creditLimit":1000000,"creditCurrency":"COP","territory":"CO","segment":"ENTERPRISE",
                                 "paymentTerms":30}
                                """.formatted(code, code, type)))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private static String partner(String code, String creditLimit, String currency, int paymentTerms) {
        return """
                {"code":"%s","legalName":"Partner %s S.A.S.","type":"RESELLER","tier":"GOLD","creditLimit":%s,
                 "creditCurrency":"%s","territory":"CO","segment":"ENTERPRISE","paymentTerms":%d}
                """.formatted(code, code, creditLimit, currency, paymentTerms);
    }

    private static String endCustomer(String resellerId, String legalName, String taxId) {
        return """
                {"resellerId":"%s","legalName":"%s","taxId":"%s","segment":"SMB","country":"CO"}
                """.formatted(resellerId, legalName, taxId);
    }
}

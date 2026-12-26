package com.nexsys.marketplace.network.api;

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
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-05 sobre H2: contrato HTTP de la red de fabricantes. Registro con programas (evento en outbox y
 * auditoria encadenada), duplicados 409, RBAC de escritura (ADMIN / SALES_MANAGER), concesion y
 * revocacion de autorizaciones, consulta de autorizacion con 403 NOT_AUTHORIZED por territorio o por
 * fecha, y partner de otro tenant 404. La RLS se prueba en {@code ManufacturerPostgresTest}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class ManufacturerApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void registrar_fabricante_escribe_outbox_y_auditoria_y_rechaza_codigo_duplicado() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        MvcResult created = mockMvc.perform(post("/api/v1/manufacturers")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(manufacturer("ACME-01", "2026-01-01", "2026-12-31")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("ACME-01"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.country").value("CO"))
                .andExpect(jsonPath("$.programs.length()").value(1))
                .andExpect(jsonPath("$.programs[0].code").value("PARTNER"))
                .andExpect(jsonPath("$.programs[0].tier").value("GOLD"))
                .andReturn();
        String manufacturerId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'ManufacturerRegistered'",
                Integer.class, tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ManufacturerRegistered' and resource_id = ?",
                Integer.class, tenant, UUID.fromString(manufacturerId))).isEqualTo(1);

        mockMvc.perform(post("/api/v1/manufacturers")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(manufacturer("ACME-01", "2026-01-01", "2026-12-31")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Codigo invalido y pais invalido: 400 del dominio/validacion.
        mockMvc.perform(post("/api/v1/manufacturers")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(manufacturer("x", "2026-01-01", "2026-12-31")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void solo_admin_o_sales_manager_escriben_y_sales_lee_la_autorizacion() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        UUID partner = insertarPartner(tenant, "P-01");

        mockMvc.perform(post("/api/v1/manufacturers")
                        .header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(manufacturer("SALES-KO", "2026-01-01", "2026-12-31")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        String manufacturerId = crearFabricante(admin, "GEN-01");
        mockMvc.perform(post("/api/v1/manufacturers/{id}/authorizations", manufacturerId)
                        .header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(grant(partner, "CO", "ENTERPRISE", "2026-01-01", "2026-12-31")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/manufacturers/{id}/authorizations", manufacturerId)
                        .header("Authorization", sales.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void concede_revoca_y_consulta_la_autorizacion_con_403_not_authorized_por_territorio_o_fecha() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        UUID partner = insertarPartner(tenant, "P-02");
        String manufacturerId = crearFabricante(admin, "GEN-02");

        MvcResult granted = mockMvc.perform(post("/api/v1/manufacturers/{id}/authorizations", manufacturerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(grant(partner, "CO", "ENTERPRISE", "2026-01-01", "2026-12-31")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.territory").value("CO"))
                .andExpect(jsonPath("$.authorizationType").value("RESELLER"))
                .andReturn();
        String authorizationId = json.readTree(granted.getResponse().getContentAsString()).path("id").asText();

        // Duplicado activo: 409 CONFLICT.
        mockMvc.perform(post("/api/v1/manufacturers/{id}/authorizations", manufacturerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(grant(partner, "CO", "ENTERPRISE", "2026-01-01", "2026-12-31")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Partner de otro tenant: 404 NOT_FOUND.
        UUID ajeno = insertarPartner(UUID.randomUUID(), "P-AJENO");
        mockMvc.perform(post("/api/v1/manufacturers/{id}/authorizations", manufacturerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(grant(ajeno, "CO", "ENTERPRISE", "2026-01-01", "2026-12-31")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        mockMvc.perform(get("/api/v1/manufacturers/{id}/authorizations", manufacturerId)
                        .param("partnerId", partner.toString())
                        .header("Authorization", sales.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(authorizationId));

        mockMvc.perform(get("/api/v1/manufacturers/{id}/authorization-check", manufacturerId)
                        .param("partnerId", partner.toString())
                        .param("territory", "co").param("segment", "ENTERPRISE")
                        .header("Authorization", sales.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorized").value(true));

        // Territorio distinto: 403 NOT_AUTHORIZED.
        mockMvc.perform(get("/api/v1/manufacturers/{id}/authorization-check", manufacturerId)
                        .param("partnerId", partner.toString())
                        .param("territory", "PE").param("segment", "ENTERPRISE")
                        .header("Authorization", sales.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));

        // Fecha posterior a validTo: 403 NOT_AUTHORIZED.
        mockMvc.perform(get("/api/v1/manufacturers/{id}/authorization-check", manufacturerId)
                        .param("partnerId", partner.toString())
                        .param("territory", "CO").param("segment", "ENTERPRISE").param("onDate", "2027-01-01")
                        .header("Authorization", sales.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));

        // Revocacion: 200, evento en outbox, y ya no autoriza.
        mockMvc.perform(delete("/api/v1/manufacturers/{id}/authorizations/{authorizationId}", manufacturerId, authorizationId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"incumplimiento\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.revokeReason").value("incumplimiento"))
                .andExpect(jsonPath("$.revokedAt").isNotEmpty());

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'AuthorizationRevoked'",
                Integer.class, tenant)).isEqualTo(1);

        mockMvc.perform(delete("/api/v1/manufacturers/{id}/authorizations/{authorizationId}", manufacturerId, authorizationId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        mockMvc.perform(get("/api/v1/manufacturers/{id}/authorization-check", manufacturerId)
                        .param("partnerId", partner.toString())
                        .param("territory", "CO").param("segment", "ENTERPRISE")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));
    }

    @Test
    void registro_certificacion_y_rechazo_de_duplicado() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = insertarPartner(tenant, "P-03");
        String manufacturerId = crearFabricante(admin, "GEN-03");

        String body = """
                {"partnerId":"%s","code":"sol-2026","validFrom":"2026-01-01","validTo":"2026-12-31"}
                """.formatted(partner);
        mockMvc.perform(post("/api/v1/manufacturers/{id}/certifications", manufacturerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("SOL-2026"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/manufacturers/{id}/certifications", manufacturerId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private String crearFabricante(TestAuth.Actor actor, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/manufacturers")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(manufacturer(code, "2026-01-01", "2026-12-31")))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private UUID insertarPartner(UUID tenant, String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                        insert into partner (id, tenant_id, code, legal_name, type, tier, status, credit_limit,
                                             credit_currency, payment_terms, risk_status, created_at, version)
                        values (?, ?, ?, ?, 'RESELLER', 'GOLD', 'ACTIVE', ?, 'COP', 0, 'NORMAL', ?, 0)
                        """, id, tenant, code, "Partner " + code, new BigDecimal("1000000"), Timestamp.from(Instant.now()));
        return id;
    }

    private static String manufacturer(String code, String validFrom, String validTo) {
        return """
                {"code":"%s","legalName":"Fabricante %s","brandName":"Marca %s","country":"CO",
                 "website":"https://example.test","programs":[{"code":"PARTNER","name":"Programa de partners",
                 "tier":"GOLD","validFrom":"%s","validTo":"%s"}]}
                """.formatted(code, code, code, validFrom, validTo);
    }

    private static String grant(UUID partnerId, String territory, String segment, String validFrom, String validTo) {
        return """
                {"partnerId":"%s","authorizationType":"RESELLER","territory":"%s","segment":"%s",
                 "validFrom":"%s","validTo":"%s"}
                """.formatted(partnerId, territory, segment, validFrom, validTo);
    }
}

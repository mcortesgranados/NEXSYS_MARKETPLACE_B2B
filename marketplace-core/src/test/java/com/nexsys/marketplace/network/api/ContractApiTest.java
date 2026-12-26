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

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-08 sobre H2: contrato HTTP de contratos, reglas y compromisos. Cubre los criterios del paquete:
 * activacion exige al menos una regla, {@code EXPIRED → ACTIVE} es {@code 409}, las reglas aplicables
 * salen ordenadas (prioridad y especificidad) y un contrato vencido no devuelve reglas, el compromiso
 * acumula sin decrecer y el consumo negativo es {@code 400}, y {@code expire-due} emite
 * {@code ContractExpired}. La RLS de las tres tablas se prueba en {@code ContractPostgresTest}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class ContractApiTest extends AbstractH2Test {

    private static final String SKU = "11111111-1111-1111-1111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void firma_registra_outbox_y_auditoria_activa_solo_con_reglas_y_no_resucita_terminados() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String partnerId = crearPartner(admin, "RES-C1");
        String manufacturerId = crearFabricante(admin, "MFR-C1");

        MvcResult signed = mockMvc.perform(post("/api/v1/contracts")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractPayload(partnerId, manufacturerId, "ctr-001", "2026-01-01", "2026-12-31")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("CTR-001"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.type").value("FRAMEWORK"))
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.autoRenew").value(true))
                .andExpect(jsonPath("$.rules.length()").value(0))
                .andExpect(jsonPath("$.commitments.length()").value(0))
                .andReturn();
        String contractId = read(signed).path("id").asText();

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'ContractSigned'",
                Integer.class, tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ContractSigned' and resource_id = ?",
                Integer.class, tenant, UUID.fromString(contractId))).isEqualTo(1);

        // Codigo duplicado en el tenant.
        mockMvc.perform(post("/api/v1/contracts")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractPayload(partnerId, manufacturerId, "CTR-001", "2026-01-01", "2026-12-31")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Sin reglas no se activa.
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        // Regla de fabricante.
        mockMvc.perform(post("/api/v1/contracts/{id}/rules", contractId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ruleType":"DISCOUNT","scope":"MANUFACTURER","value":{"percent":10},"priority":100,"stackable":true}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ruleType").value("DISCOUNT"))
                .andExpect(jsonPath("$.scope").value("MANUFACTURER"))
                .andExpect(jsonPath("$.specificity").value(1))
                .andExpect(jsonPath("$.value.percent").value(10));

        // Mismo tipo y prioridad: 409.
        mockMvc.perform(post("/api/v1/contracts/{id}/rules", contractId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ruleType":"DISCOUNT","scope":"MANUFACTURER","value":{"percent":5},"priority":100}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ContractRuleAdded'",
                Integer.class, tenant)).isEqualTo(1);

        // Activa, suspende, reactiva y termina.
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.rules.length()").value(1));
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'ContractActivated'",
                Integer.class, tenant)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/contracts/{id}/suspend", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mockMvc.perform(post("/api/v1/contracts/{id}/suspend", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/contracts/{id}/terminate", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TERMINATED"));
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        mockMvc.perform(post("/api/v1/contracts/{id}/rules", contractId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ruleType":"TERRITORY","value":{"territories":["CO"]},"priority":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        // Listado del tenant con sus reglas.
        mockMvc.perform(get("/api/v1/contracts").param("partnerId", partnerId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(contractId))
                .andExpect(jsonPath("$[0].status").value("TERMINATED"));
    }

    @Test
    void reglas_aplicables_excluyen_el_contrato_vencido_y_ordenan_por_prioridad_y_especificidad() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID otroTenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor adminOtro = testAuth.actorFor(otroTenant, "ADMIN");
        String partnerId = crearPartner(admin, "RES-C2");
        String manufacturerId = crearFabricante(admin, "MFR-C2");
        String partnerOtro = crearPartner(adminOtro, "RES-C2B");

        String contractId = firmar(admin, partnerId, manufacturerId, "CTR-002", "2026-01-01", "2026-12-31");
        // prioridad 5, fabricante
        agregarRegla(admin, contractId, """
                {"ruleType":"PAYMENT_TERM","scope":"MANUFACTURER","value":{"days":45},"priority":5}""");
        // prioridad 10, fabricante
        agregarRegla(admin, contractId, """
                {"ruleType":"DISCOUNT","scope":"MANUFACTURER","value":{"percent":8},"priority":10}""");
        // prioridad 10, SKU: va antes que la de fabricante a igual prioridad
        agregarRegla(admin, contractId, """
                {"ruleType":"PRICE_LIST","scope":"SKU","scopeRef":"%s","value":{"list":"GOLD"},"priority":10}"""
                .formatted(SKU));
        activar(admin, contractId);

        mockMvc.perform(get("/api/v1/contracts/applicable-rules")
                        .param("partnerId", partnerId).param("manufacturerId", manufacturerId)
                        .param("skuId", SKU).param("onDate", "2026-06-01")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].ruleType").value("PAYMENT_TERM"))
                .andExpect(jsonPath("$[0].priority").value(5))
                .andExpect(jsonPath("$[1].ruleType").value("PRICE_LIST"))
                .andExpect(jsonPath("$[1].scope").value("SKU"))
                .andExpect(jsonPath("$[1].specificity").value(4))
                .andExpect(jsonPath("$[2].ruleType").value("DISCOUNT"))
                .andExpect(jsonPath("$[2].specificity").value(1));

        // Un contrato vencido (onDate posterior a validTo) no devuelve reglas; antes de validFrom tampoco.
        mockMvc.perform(get("/api/v1/contracts/applicable-rules")
                        .param("partnerId", partnerId).param("manufacturerId", manufacturerId)
                        .param("skuId", SKU).param("onDate", "2027-01-01")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/contracts/applicable-rules")
                        .param("partnerId", partnerId).param("manufacturerId", manufacturerId)
                        .param("skuId", SKU).param("onDate", "2025-12-31")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Un SKU distinto solo recibe las reglas de fabricante.
        mockMvc.perform(get("/api/v1/contracts/applicable-rules")
                        .param("partnerId", partnerId).param("manufacturerId", manufacturerId)
                        .param("skuId", UUID.randomUUID().toString()).param("onDate", "2026-06-01")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // El partner de otro tenant es 404 y el contrato de este tenant no aparece en el otro.
        mockMvc.perform(get("/api/v1/contracts/applicable-rules")
                        .param("partnerId", partnerId).param("manufacturerId", manufacturerId)
                        .param("onDate", "2026-06-01")
                        .header("Authorization", adminOtro.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/api/v1/contracts").header("Authorization", adminOtro.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", contractId).header("Authorization", adminOtro.bearer()))
                .andExpect(status().isNotFound());
        assertThat(partnerOtro).isNotBlank();

        // RBAC/ABAC: SALES lee (contract:read) pero no escribe (403 FORBIDDEN); VIEWER no lee (403 NOT_AUTHORIZED).
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        TestAuth.Actor viewer = testAuth.actorFor(tenant, "VIEWER");
        mockMvc.perform(get("/api/v1/contracts").header("Authorization", sales.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/contracts/{id}/suspend", contractId).header("Authorization", sales.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/contracts").header("Authorization", viewer.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));
    }

    @Test
    void compromiso_acumula_sin_decrecer_y_expire_due_vence_y_emite_contract_expired() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String partnerId = crearPartner(admin, "RES-C3");
        String manufacturerId = crearFabricante(admin, "MFR-C3");

        // Contrato 1: vigente en hoy, con compromiso.
        String vigenteId = firmar(admin, partnerId, manufacturerId, "CTR-003", "2026-01-01", "2027-12-31");
        agregarRegla(admin, vigenteId, """
                {"ruleType":"COMMITMENT","value":{"minimumQuantity":10,"minimumAmount":1000},"priority":10}""");
        activar(admin, vigenteId);

        MvcResult opened = mockMvc.perform(post("/api/v1/contracts/{id}/commitments", vigenteId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"periodStart":"2026-01-01","periodEnd":"2026-03-31","minimumQuantity":10,
                                 "minimumAmount":1000,"currency":"cop"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.consumedQuantity").value(0))
                .andExpect(jsonPath("$.consumedAmount").value(0.0))
                .andExpect(jsonPath("$.reachedMinimum").value(false))
                .andReturn();
        String commitmentId = read(opened).path("id").asText();

        // Mismo periodo: 409.
        mockMvc.perform(post("/api/v1/contracts/{id}/commitments", vigenteId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"periodStart":"2026-01-01","periodEnd":"2026-03-31","minimumQuantity":5,"currency":"COP"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Consumo parcial: suma y sigue OPEN.
        mockMvc.perform(post("/api/v1/contracts/{id}/commitments/{commitmentId}/consume", vigenteId, commitmentId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":4,\"amount\":400}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consumedQuantity").value(4))
                .andExpect(jsonPath("$.consumedAmount").value(400.0))
                .andExpect(jsonPath("$.status").value("OPEN"));

        // Segundo consumo: alcanza el minimo y queda MET.
        mockMvc.perform(post("/api/v1/contracts/{id}/commitments/{commitmentId}/consume", vigenteId, commitmentId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":6,\"amount\":600}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consumedQuantity").value(10))
                .andExpect(jsonPath("$.consumedAmount").value(1000.0))
                .andExpect(jsonPath("$.status").value("MET"))
                .andExpect(jsonPath("$.reachedMinimum").value(true));

        // Consumo negativo: 400 VALIDATION_FAILED y nada cambia.
        mockMvc.perform(post("/api/v1/contracts/{id}/commitments/{commitmentId}/consume", vigenteId, commitmentId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":-1,\"amount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(jdbc.queryForObject(
                "select consumed_quantity from contract_commitment where id = ?", Integer.class,
                UUID.fromString(commitmentId))).isEqualTo(10);

        // Compromiso que no es de este contrato: 404.
        String otroContrato = firmar(admin, partnerId, manufacturerId, "CTR-004", "2026-01-01", "2027-12-31");
        mockMvc.perform(post("/api/v1/contracts/{id}/commitments/{commitmentId}/consume", otroContrato, commitmentId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1,\"amount\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ContractCommitmentOpened'",
                Integer.class, tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ContractCommitmentConsumed'",
                Integer.class, tenant)).isEqualTo(2);

        // Contrato 2: ACTIVE con validTo ya pasada -> expire-due lo vence y emite ContractExpired.
        String vencidoId = firmar(admin, partnerId, manufacturerId, "CTR-005", "2026-01-01", "2026-06-30");
        agregarRegla(admin, vencidoId, """
                {"ruleType":"DISCOUNT","value":{"percent":3},"priority":10}""");
        activar(admin, vencidoId);

        mockMvc.perform(post("/api/v1/contracts/expire-due").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expired").value(1))
                .andExpect(jsonPath("$.today").value(LocalDate.now(java.time.Clock.systemUTC()).toString()));
        assertThat(jdbc.queryForObject("select status from contract where id = ?", String.class,
                UUID.fromString(vencidoId))).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'ContractExpired' and aggregate_id = ?",
                Integer.class, tenant, UUID.fromString(vencidoId))).isEqualTo(1);

        // Segunda pasada: ya no hay nada que vencer y el vencido no vuelve a ACTIVE.
        mockMvc.perform(post("/api/v1/contracts/expire-due").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expired").value(0));
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", vencidoId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        // Un contrato EXPIRED no admite reglas ni compromisos nuevos.
        mockMvc.perform(post("/api/v1/contracts/{id}/rules", vencidoId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ruleType":"TERRITORY","value":{"territories":["CO"]},"priority":2}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    private JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String firmar(TestAuth.Actor actor, String partnerId, String manufacturerId, String code,
                          String validFrom, String validTo) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/contracts")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractPayload(partnerId, manufacturerId, code, validFrom, validTo)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private void agregarRegla(TestAuth.Actor actor, String contractId, String rule) throws Exception {
        mockMvc.perform(post("/api/v1/contracts/{id}/rules", contractId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rule))
                .andExpect(status().isCreated());
    }

    private void activar(TestAuth.Actor actor, String contractId) throws Exception {
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", contractId).header("Authorization", actor.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    private String crearPartner(TestAuth.Actor actor, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/partners")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","legalName":"Partner %s S.A.S.","type":"RESELLER","tier":"GOLD",
                                 "creditLimit":1000000,"creditCurrency":"COP","territory":"CO","segment":"ENTERPRISE",
                                 "paymentTerms":30}
                                """.formatted(code, code)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearFabricante(TestAuth.Actor actor, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/manufacturers")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","legalName":"Fabricante %s","brandName":"Marca %s","country":"CO",
                                 "website":"https://example.test","programs":[{"code":"PARTNER","name":"Programa de partners",
                                 "tier":"GOLD","validFrom":"2026-01-01","validTo":"2027-12-31"}]}
                                """.formatted(code, code, code)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private static String contractPayload(String partnerId, String manufacturerId, String code, String validFrom,
                                          String validTo) {
        return """
                {"partnerId":"%s","manufacturerId":"%s","code":"%s","type":"FRAMEWORK","currency":"COP",
                 "validFrom":"%s","validTo":"%s","paymentTerms":30,"creditLimit":5000000,"autoRenew":true}
                """.formatted(partnerId, manufacturerId, code, validFrom, validTo);
    }
}

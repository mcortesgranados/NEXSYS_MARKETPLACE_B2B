package com.nexsys.marketplace.subscriptions.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.billing.app.RenewalCompletedBillingHandler;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import com.nexsys.marketplace.shared.inbox.app.DeliveryOutcome;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.app.ProvisioningSagaHandler;
import com.nexsys.marketplace.subscriptions.app.RenewalDueJob;
import com.nexsys.marketplace.subscriptions.domain.RenewalPricingPort;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E10 — renovaciones (WF-36) contra PostgreSQL real: job renewal-due idempotente, cotizacion con el
 * puerto de Pricing (aqui fijo para no montar el catalogo de precios), confirmacion con el cupo real
 * de Ordering, factura RENEWAL del consumidor de Billing y camino LAPSED cuando no hay cupo.
 */
@AutoConfigureMockMvc
@Import({TestAuthConfiguration.class, RenewalPostgresTest.FixedPricingConfiguration.class})
class RenewalPostgresTest extends AbstractPostgresTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final BigDecimal PRECIO_RENOVACION = new BigDecimal("438000.00");

    @TestConfiguration
    static class FixedPricingConfiguration {
        @Bean
        @Primary
        RenewalPricingPort fixedRenewalPricing() {
            return (partnerId, skuId, quantity, termMonths) ->
                    new RenewalPricingPort.Quote(UUID.randomUUID(), "COP", PRECIO_RENOVACION);
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TestAuth testAuth;
    @Autowired
    private TenantService tenantService;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private ProvisioningSagaHandler provisioningSaga;
    @Autowired
    private RenewalCompletedBillingHandler renewalCompletedBilling;
    @Autowired
    private RenewalDueJob renewalDueJob;

    @Test
    void el_job_agenda_una_vez_cotiza_confirma_con_cupo_y_billing_factura_la_renovacion() throws Exception {
        Escenario esc = crearEscenario("REN", true);
        UUID id = suscripcionActiva(esc, 10);

        assertThat(renewalDueJob.runOnce(LocalDate.of(2026, 12, 15))).isGreaterThanOrEqualTo(1);
        assertThat(renewalDueJob.runOnce(LocalDate.of(2026, 12, 15))).isZero();
        Map<String, Object> renewal = enTenant(esc.tenantId(), () -> jdbc.queryForMap(
                "select id, status, due_date from renewal where subscription_id = ?", id));
        UUID renewalId = (UUID) renewal.get("id");
        assertThat(renewal.get("status")).isEqualTo("SCHEDULED");
        assertThat(renewal.get("due_date").toString()).isEqualTo("2027-01-01");
        assertThat(contar(esc.tenantId(), "select count(*) from renewal where subscription_id = ?", id)).isEqualTo(1);
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RenewalDue'", renewalId)).isEqualTo(1);

        // Agendar de nuevo por API devuelve la misma renovacion, sin segundo RenewalDue.
        mockMvc.perform(post("/api/v1/subscriptions/{id}/renewals", id).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(renewalId.toString()));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RenewalDue'", renewalId)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/renewals/{id}/quote", renewalId).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUOTED"))
                .andExpect(jsonPath("$.amount").value(438000.0));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RenewalQuoted'", renewalId)).isEqualTo(1);

        String clave = UUID.randomUUID().toString();
        MvcResult confirmada = confirmar(esc, renewalId, clave)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RENEWED"))
                .andReturn();
        // Misma clave: replay idempotente, sin segunda extension ni segundo evento.
        String replay = confirmar(esc, renewalId, clave).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JSON.readTree(replay).path("status").asText()).isEqualTo("RENEWED");
        assertThat(confirmada.getResponse().getContentAsString()).contains("RENEWED");

        mockMvc.perform(get("/api/v1/subscriptions/{id}", id).header("Authorization", esc.actor().bearer()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.startDate").value("2026-01-01"))
                .andExpect(jsonPath("$.endDate").value("2028-01-01"));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RenewalCompleted'", renewalId)).isEqualTo(1);
        assertThat(enTenant(esc.tenantId(), () -> jdbc.queryForObject(
                "select reserved_amount from credit_account where partner_id = ?", BigDecimal.class, esc.partnerId())))
                .isEqualByComparingTo("438000");
        // Una fila por termino: la activacion registro 2026-01-01..2027-01-01 y la renovacion 2027-01-01..2028-01-01.
        assertThat(contar(esc.tenantId(), "select count(*) from commitment_consumption where subscription_id = ? and amount = 43800", id)).isEqualTo(2);
        assertThat(contar(esc.tenantId(), "select count(*) from commitment_consumption where subscription_id = ? and period_start = DATE '2027-01-01'", id)).isEqualTo(1);

        assertThat(renewalCompletedBilling.receive(evento(esc.tenantId(), renewalId, "RenewalCompleted")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        Map<String, Object> factura = enTenant(esc.tenantId(), () -> jdbc.queryForMap(
                "select source_type, subtotal, status from invoice where source_id = ?", renewalId));
        assertThat(factura.get("source_type")).isEqualTo("RENEWAL");
        assertThat((BigDecimal) factura.get("subtotal")).isEqualByComparingTo("438000");
        assertThat(renewalCompletedBilling.receive(evento(esc.tenantId(), renewalId, "RenewalCompleted")))
                .isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(contar(esc.tenantId(), "select count(*) from invoice where source_id = ?", renewalId)).isEqualTo(1);
    }

    @Test
    void sin_cupo_la_renovacion_queda_lapsed_y_la_suscripcion_no_se_extiende() throws Exception {
        Escenario esc = crearEscenario("LAP", false);
        UUID id = suscripcionActiva(esc, 10);
        renewalDueJob.runOnce(LocalDate.of(2026, 12, 22));
        UUID renewalId = enTenant(esc.tenantId(), () -> jdbc.queryForObject(
                "select id from renewal where subscription_id = ?", UUID.class, id));
        mockMvc.perform(post("/api/v1/renewals/{id}/quote", renewalId).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());

        confirmar(esc, renewalId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LAPSED"));

        mockMvc.perform(get("/api/v1/subscriptions/{id}", id).header("Authorization", esc.actor().bearer()))
                .andExpect(jsonPath("$.endDate").value("2027-01-01"));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RenewalCompleted'", renewalId)).isZero();
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RenewalLapsed'", renewalId)).isEqualTo(1);
    }

    @Test
    void auto_renew_false_no_genera_renovacion_y_la_api_responde_409() throws Exception {
        Escenario esc = crearEscenario("NOR", true);
        String creada = mockMvc.perform(post("/api/v1/subscriptions")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","skuId":"%s","quantity":10,"termMonths":12,"startDate":"2026-01-01","autoRenew":false,"currency":"COP","unitPrice":365.00}
                                """.formatted(esc.partnerId(), UUID.randomUUID())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(creada).path("id").asText());
        assertThat(provisioningSaga.receive(evento(esc.tenantId(), id, "ProvisioningRequested"))).isEqualTo(DeliveryOutcome.PROCESSED);

        renewalDueJob.runOnce(LocalDate.of(2026, 12, 15));

        assertThat(contar(esc.tenantId(), "select count(*) from renewal where subscription_id = ?", id)).isZero();
        mockMvc.perform(post("/api/v1/subscriptions/{id}/renewals", id).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    // ---------------------------------------------------------------------------------------------

    private record Escenario(UUID tenantId, UUID partnerId, TestAuth.Actor actor) {
    }

    private Escenario crearEscenario(String prefix, boolean conCupo) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        UUID tenantId = tenantService.create(new CreateTenantRequest(code.toUpperCase(), "Tenant " + prefix,
                TenantType.RESELLER, "COP", "America/Bogota")).id();
        UUID partnerId = UUID.randomUUID();
        ejecutarEnTenant(tenantId, () -> jdbc.update("""
                INSERT INTO partner (id, tenant_id, code, legal_name, type, tier, status, credit_currency, created_at)
                VALUES (?, ?, ?, 'Partner de prueba', 'RESELLER', 'SILVER', 'ACTIVE', 'COP', now())
                """, partnerId, tenantId, "P-" + partnerId.toString().substring(0, 8)));
        if (conCupo) {
            ejecutarEnTenant(tenantId, () -> jdbc.update("""
                    INSERT INTO credit_account (id, tenant_id, partner_id, currency, limit_amount, reserved_amount,
                                                consumed_amount, version, created_at, updated_at)
                    VALUES (?, ?, ?, 'COP', 100000000, 0, 0, 0, now(), now())
                    """, UUID.randomUUID(), tenantId, partnerId));
        }
        return new Escenario(tenantId, partnerId, testAuth.actorFor(tenantId, "SALES"));
    }

    private UUID suscripcionActiva(Escenario esc, int quantity) throws Exception {
        String creada = mockMvc.perform(post("/api/v1/subscriptions")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","skuId":"%s","quantity":%d,"termMonths":12,"startDate":"2026-01-01","autoRenew":true,"currency":"COP","unitPrice":365.00}
                                """.formatted(esc.partnerId(), UUID.randomUUID(), quantity)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(creada).path("id").asText());
        assertThat(provisioningSaga.receive(evento(esc.tenantId(), id, "ProvisioningRequested"))).isEqualTo(DeliveryOutcome.PROCESSED);
        return id;
    }

    private org.springframework.test.web.servlet.ResultActions confirmar(Escenario esc, UUID renewalId, String key)
            throws Exception {
        return mockMvc.perform(post("/api/v1/renewals/{id}/confirm", renewalId)
                .header("Authorization", esc.actor().bearer())
                .header(IdempotencyService.HEADER, key));
    }

    private EventEnvelope evento(UUID tenant, UUID aggregateId, String eventType) {
        Map<String, Object> row = enTenant(tenant, () -> jdbc.queryForMap(
                "select id, tenant_id, aggregate_type, aggregate_id, aggregate_version, event_type, event_version, "
                        + "correlation_id, causation_id, occurred_at from outbox_event "
                        + "where tenant_id = ? and aggregate_id = ? and event_type = ? order by occurred_at desc limit 1",
                tenant, aggregateId, eventType));
        String payload = enTenant(tenant, () -> jdbc.queryForObject("select payload from outbox_event where id = ?",
                String.class, row.get("id")));
        Object occurred = row.get("occurred_at");
        Instant occurredAt = occurred instanceof OffsetDateTime offset ? offset.toInstant() : ((Timestamp) occurred).toInstant();
        return new EventEnvelope((UUID) row.get("id"), (UUID) row.get("tenant_id"), (String) row.get("aggregate_type"),
                (UUID) row.get("aggregate_id"), ((Number) row.get("aggregate_version")).intValue(),
                (String) row.get("event_type"), ((Number) row.get("event_version")).intValue(),
                (String) row.get("correlation_id"), (UUID) row.get("causation_id"), payload, occurredAt);
    }

    private int contar(UUID tenant, String sql, Object... args) {
        Integer count = enTenant(tenant, () -> jdbc.queryForObject(sql, Integer.class, args));
        return count == null ? 0 : count;
    }

    private <T> T enTenant(UUID tenant, java.util.function.Supplier<T> action) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            return transactions.execute(status -> action.get());
        }
    }

    private void ejecutarEnTenant(UUID tenant, Runnable action) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            transactions.executeWithoutResult(status -> action.run());
        }
    }
}

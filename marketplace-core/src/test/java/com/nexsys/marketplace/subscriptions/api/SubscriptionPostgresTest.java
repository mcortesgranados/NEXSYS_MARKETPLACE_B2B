package com.nexsys.marketplace.subscriptions.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.billing.app.SeatChangedBillingHandler;
import com.nexsys.marketplace.billing.app.SubscriptionActivatedBillingHandler;
import com.nexsys.marketplace.billing.app.SubscriptionCancelledBillingHandler;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import com.nexsys.marketplace.shared.inbox.app.DeliveryOutcome;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.app.ProvisioningSagaHandler;
import com.nexsys.marketplace.subscriptions.domain.Entitlement;
import com.nexsys.marketplace.subscriptions.domain.EntitlementRepository;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import com.nexsys.marketplace.tenancy.app.TenantService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
 * E10 contra PostgreSQL real (V16 + RLS): suscripcion, saga de aprovisionamiento, entitlement,
 * cambios de asientos con prorrateo y la facturacion/notas credito que disparan los consumidores.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class SubscriptionPostgresTest extends AbstractPostgresTest {

    private static final ObjectMapper JSON = new ObjectMapper();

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
    private SubscriptionActivatedBillingHandler activatedBilling;
    @Autowired
    private SeatChangedBillingHandler seatChangedBilling;
    @Autowired
    private SubscriptionCancelledBillingHandler cancelledBilling;
    @Autowired
    private EntitlementRepository entitlements;

    @Test
    void crear_provisionar_activar_factura_inicial_y_cambios_de_asientos_con_prorrateo() throws Exception {
        Escenario esc = crearEscenario("SUB");
        UUID sku = UUID.randomUUID();
        String clave = UUID.randomUUID().toString();
        String body = suscripcionBody(esc.partnerId(), sku, 100, LocalDate.of(2026, 1, 1), 12);

        String creada = crearSuscripcion(esc, clave, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PROVISIONING"))
                .andExpect(jsonPath("$.quantity").value(100))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(creada).path("id").asText());
        // Misma clave y cuerpo: replay idempotente sin segunda suscripcion ni segundo evento.
        crearSuscripcion(esc, clave, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()));
        assertThat(contar(esc.tenantId(), "select count(*) from subscription where id = ?", id)).isEqualTo(1);
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'ProvisioningRequested'", id)).isEqualTo(1);

        // El saga consume ProvisioningRequested: el stub del fabricante responde y la suscripcion queda ACTIVE.
        assertThat(provisioningSaga.receive(evento(esc.tenantId(), id, "ProvisioningRequested")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        mockMvc.perform(get("/api/v1/subscriptions/{id}", id).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.manufacturerSubscriptionId").value("MFG-SUB-" + id.toString().substring(0, 8)));
        mockMvc.perform(get("/api/v1/subscriptions/{id}/entitlement", id).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats").value(100))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'SubscriptionActivated'", id)).isEqualTo(1);
        // Reentrega del mismo evento: el inbox la descarta y no hay segunda activacion.
        assertThat(provisioningSaga.receive(evento(esc.tenantId(), id, "ProvisioningRequested")))
                .isEqualTo(DeliveryOutcome.DUPLICATE);

        // Billing consume SubscriptionActivated: factura inicial SUBSCRIPTION por 100 x 365 x 12 = 438.000 + impuesto.
        assertThat(activatedBilling.receive(evento(esc.tenantId(), id, "SubscriptionActivated")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        Map<String, Object> factura = enTenant(esc.tenantId(), () -> jdbc.queryForMap(
                "select id, source_type, status, subtotal, total from invoice where subscription_id = ?", id));
        assertThat(factura.get("source_type")).isEqualTo("SUBSCRIPTION");
        assertThat((BigDecimal) factura.get("subtotal")).isEqualByComparingTo("438000");
        assertThat(((BigDecimal) factura.get("total")).compareTo((BigDecimal) factura.get("subtotal"))).isGreaterThanOrEqualTo(0);
        assertThat(activatedBilling.receive(evento(esc.tenantId(), id, "SubscriptionActivated")))
                .isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(contar(esc.tenantId(), "select count(*) from invoice where subscription_id = ?", id)).isEqualTo(1);

        // Cambio de +10 asientos el dia 183 (2026-07-02): 10 x 4.380 x 183 / 365 = 21.960,0000 exactos.
        UUID sc1 = UUID.randomUUID();
        cambiarAsientos(esc, id, UUID.randomUUID().toString(), sc1, 10, "2026-07-02")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityBefore").value(100))
                .andExpect(jsonPath("$.quantityAfter").value(110))
                .andExpect(jsonPath("$.prorationAmount").value(21960.0));
        // Repetir con el mismo seatChangeId y otra Idempotency-Key no duplica asiento ni evento.
        cambiarAsientos(esc, id, UUID.randomUUID().toString(), sc1, 10, "2026-07-02")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.prorationAmount").value(21960.0));
        assertThat(contar(esc.tenantId(), "select count(*) from seat_change where subscription_id = ?", id)).isEqualTo(1);
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'SeatChanged'", id)).isEqualTo(1);

        assertThat(seatChangedBilling.receive(evento(esc.tenantId(), id, "SeatChanged")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        Map<String, Object> facturaAsientos = enTenant(esc.tenantId(), () -> jdbc.queryForMap(
                "select subtotal, status from invoice where source_type = 'SEAT_CHANGE' and source_id = ?", sc1));
        assertThat((BigDecimal) facturaAsientos.get("subtotal")).isEqualByComparingTo("21960");
        assertThat(seatChangedBilling.receive(evento(esc.tenantId(), id, "SeatChanged")))
                .isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(contar(esc.tenantId(), "select count(*) from invoice where source_type = 'SEAT_CHANGE' and source_id = ?", sc1)).isEqualTo(1);

        // Baja de los mismos 10 asientos el mismo dia: prorrateo negativo y nota credito por 21.960.
        UUID sc2 = UUID.randomUUID();
        cambiarAsientos(esc, id, UUID.randomUUID().toString(), sc2, -10, "2026-07-02")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityAfter").value(100))
                .andExpect(jsonPath("$.prorationAmount").value(-21960.0));
        assertThat(seatChangedBilling.receive(evento(esc.tenantId(), id, "SeatChanged")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        assertThat(contar(esc.tenantId(), "select count(*) from credit_note cn join invoice i on i.id = cn.invoice_id where i.subscription_id = ?", id)).isEqualTo(1);
        assertThat(enTenant(esc.tenantId(), () -> jdbc.queryForObject(
                "select cn.amount from credit_note cn join invoice i on i.id = cn.invoice_id where i.subscription_id = ?", BigDecimal.class, id)))
                .isEqualByComparingTo("21960");

        // RLS: otro tenant no ve la suscripcion ni su entitlement.
        Escenario otro = crearEscenario("OTR");
        mockMvc.perform(get("/api/v1/subscriptions/{id}", id).header("Authorization", otro.actor().bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/subscriptions/{id}/entitlement", id).header("Authorization", otro.actor().bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void asiento_negativo_es_422_y_cambiar_en_suspended_es_409() throws Exception {
        Escenario esc = crearEscenario("NEG");
        String id = suscripcionActiva(esc, UUID.randomUUID(), 10);

        cambiarAsientos(esc, UUID.fromString(id), UUID.randomUUID().toString(), UUID.randomUUID(), -11, "2026-03-01")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SEAT_QUANTITY_NEGATIVE"));

        mockMvc.perform(post("/api/v1/subscriptions/{id}/entitlement/revoke", id)
                        .header("Authorization", esc.actor().bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.statusReason").value("ENTITLEMENT_REVOKED"));

        cambiarAsientos(esc, UUID.fromString(id), UUID.randomUUID().toString(), UUID.randomUUID(), 1, "2026-03-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    void activar_sin_entitlement_es_409_y_con_asientos_distintos_tambien() throws Exception {
        Escenario esc = crearEscenario("ENT");
        String creada = crearSuscripcion(esc, UUID.randomUUID().toString(),
                suscripcionBody(esc.partnerId(), UUID.randomUUID(), 10, LocalDate.of(2026, 1, 1), 12))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(creada).path("id").asText());

        mockMvc.perform(post("/api/v1/subscriptions/{id}/activate", id).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_MISSING"));

        // El fabricante entrego un entitlement con 9 asientos para una suscripcion de 10: no activa.
        enTenant(esc.tenantId(), () -> entitlements.saveAndFlush(Entitlement.received(esc.tenantId(), id,
                "MFG-ENT-" + UUID.randomUUID().toString().substring(0, 8), 9, Instant.now().plusSeconds(86400), Instant.now())));
        mockMvc.perform(post("/api/v1/subscriptions/{id}/activate", id).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_MISMATCH"));
        mockMvc.perform(get("/api/v1/subscriptions/{id}", id).header("Authorization", esc.actor().bearer()))
                .andExpect(jsonPath("$.status").value("PROVISIONING"));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'SubscriptionActivated'", id)).isZero();
    }

    @Test
    void cancelar_fuera_de_ventana_es_409_y_dentro_emite_nota_credito_por_lo_no_consumido() throws Exception {
        Escenario esc = crearEscenario("CAN");
        LocalDate hoy = LocalDate.now();
        String cerrada = crearSuscripcion(esc, UUID.randomUUID().toString(),
                suscripcionBody(esc.partnerId(), UUID.randomUUID(), 10, hoy.minusMonths(11).minusDays(5), 12))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID idCerrada = UUID.fromString(JSON.readTree(cerrada).path("id").asText());
        activarPorSaga(esc, idCerrada);
        mockMvc.perform(post("/api/v1/subscriptions/{id}/cancel", idCerrada)
                        .header("Authorization", esc.admin().bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"tarde\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANCELLATION_WINDOW_CLOSED"));

        String abierta = crearSuscripcion(esc, UUID.randomUUID().toString(),
                suscripcionBody(esc.partnerId(), UUID.randomUUID(), 10, hoy, 12))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(abierta).path("id").asText());
        activarPorSaga(esc, id);
        assertThat(activatedBilling.receive(evento(esc.tenantId(), id, "SubscriptionActivated")))
                .isEqualTo(DeliveryOutcome.PROCESSED);

        MvcResult cancelada = mockMvc.perform(post("/api/v1/subscriptions/{id}/cancel", id)
                        .header("Authorization", esc.admin().bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"fin del piloto\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andReturn();
        assertThat(cancelada.getResponse().getContentAsString()).contains("fin del piloto");
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'SubscriptionCancelled'", id)).isEqualTo(1);

        assertThat(cancelledBilling.receive(evento(esc.tenantId(), id, "SubscriptionCancelled")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        // El importe no consumido se acredita contra la factura vigente de la suscripcion.
        assertThat(contar(esc.tenantId(), "select count(*) from credit_note cn join invoice i on i.id = cn.invoice_id where i.subscription_id = ?", id)).isEqualTo(1);
        assertThat(cancelledBilling.receive(evento(esc.tenantId(), id, "SubscriptionCancelled")))
                .isEqualTo(DeliveryOutcome.DUPLICATE);
    }

    // ---------------------------------------------------------------------------------------------

    private record Escenario(UUID tenantId, UUID partnerId, TestAuth.Actor actor, TestAuth.Actor admin) {
    }

    private Escenario crearEscenario(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        UUID tenantId = tenantService.create(new CreateTenantRequest(code.toUpperCase(), "Tenant " + prefix,
                TenantType.RESELLER, "COP", "America/Bogota")).id();
        UUID partnerId = UUID.randomUUID();
        ejecutarEnTenant(tenantId, () -> jdbc.update("""
                INSERT INTO partner (id, tenant_id, code, legal_name, type, tier, status, credit_currency, created_at)
                VALUES (?, ?, ?, 'Partner de prueba', 'RESELLER', 'SILVER', 'ACTIVE', 'COP', now())
                """, partnerId, tenantId, "P-" + partnerId.toString().substring(0, 8)));
        return new Escenario(tenantId, partnerId, testAuth.actorFor(tenantId, "SALES"),
                testAuth.actorFor(tenantId, "ADMIN"));
    }

    private static String suscripcionBody(UUID partnerId, UUID skuId, int quantity, LocalDate startDate, int termMonths) {
        return """
                {"partnerId":"%s","skuId":"%s","quantity":%d,"termMonths":%d,"startDate":"%s","autoRenew":true,"currency":"COP","unitPrice":365.00}
                """.formatted(partnerId, skuId, quantity, termMonths, startDate);
    }

    private org.springframework.test.web.servlet.ResultActions crearSuscripcion(Escenario esc, String key, String body)
            throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/v1/subscriptions")
                .header("Authorization", esc.actor().bearer())
                .header(IdempotencyService.HEADER, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        return mockMvc.perform(builder);
    }

    private org.springframework.test.web.servlet.ResultActions cambiarAsientos(Escenario esc, UUID id, String key,
                                                                               UUID seatChangeId, int delta, String effectiveDate)
            throws Exception {
        return mockMvc.perform(post("/api/v1/subscriptions/{id}/seat-changes", id)
                .header("Authorization", esc.admin().bearer())
                .header(IdempotencyService.HEADER, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"seatChangeId\":\"%s\",\"delta\":%d,\"effectiveDate\":\"%s\"}".formatted(seatChangeId, delta, effectiveDate)));
    }

    /** Crea la suscripcion con el actor dado y la lleva a ACTIVE consumiendo el saga real. */
    private String suscripcionActiva(Escenario esc, UUID sku, int quantity) throws Exception {
        String creada = crearSuscripcion(esc, UUID.randomUUID().toString(),
                suscripcionBody(esc.partnerId(), sku, quantity, LocalDate.of(2026, 1, 1), 12))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(creada).path("id").asText());
        activarPorSaga(esc, id);
        return id.toString();
    }

    private void activarPorSaga(Escenario esc, UUID id) {
        assertThat(provisioningSaga.receive(evento(esc.tenantId(), id, "ProvisioningRequested")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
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

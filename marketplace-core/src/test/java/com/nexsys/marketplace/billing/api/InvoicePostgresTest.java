package com.nexsys.marketplace.billing.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.billing.app.InvoiceService;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class InvoicePostgresTest extends AbstractPostgresTest {

    private static final UUID SKU = UUID.fromString("33333333-3333-3333-3333-333333333333");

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
    private InvoiceService invoiceService;

    @Autowired
    private Clock clock;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void orden_cumplida_factura_pago_nota_credito_y_cartera() throws Exception {
        Escenario escenario = crearEscenario("INV");
        String orderId = crearOrdenCumplida(escenario);
        LocalDate today = LocalDate.now(clock);

        String invoiceBody = """
                {"orderId":"%s","dueDate":"%s"}
                """.formatted(orderId, today);
        MvcResult created = mockMvc.perform(post("/api/v1/invoices")
                        .header("Authorization", escenario.actor().bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invoiceBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.invoiceNumber").value(org.hamcrest.Matchers.startsWith("INV-")))
                .andExpect(jsonPath("$.subtotal").value(7990000.0))
                .andExpect(jsonPath("$.taxTotal").value(1518100.0))
                .andExpect(jsonPath("$.total").value(9508100.0))
                .andReturn();

        JsonNode invoice = json.readTree(created.getResponse().getContentAsString());
        String invoiceId = invoice.path("id").asText();
        assertThat(invoice.path("lines").size()).isEqualTo(1);
        assertThat(invoice.path("lines").get(0).path("taxRate").asDouble()).isEqualTo(19.0);

        // El cupo reservado por la orden se convirtio en consumo por el total facturado.
        assertThat(consultarEnTenant(escenario.tenantId(), "select reserved_amount::text from credit_account where partner_id = ?",
                escenario.partnerId())).isEqualTo("0.0000");
        assertThat(consultarEnTenant(escenario.tenantId(), "select consumed_amount::text from credit_account where partner_id = ?",
                escenario.partnerId())).isEqualTo("9508100.0000");
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'InvoiceIssued'",
                UUID.fromString(invoiceId))).isEqualTo(1);

        // Doble emision por el mismo origen: 409 y una sola factura.
        mockMvc.perform(post("/api/v1/invoices")
                        .header("Authorization", escenario.actor().bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invoiceBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVOICE_ALREADY_EXISTS"));
        assertThat(contarEnTenant(escenario.tenantId(), "select count(*) from invoice where order_id = ?",
                UUID.fromString(orderId))).isEqualTo(1);

        // Pago parcial idempotente.
        String paymentKey = UUID.randomUUID().toString();
        String paymentBody = """
                {"paymentReference":"PAY-%s","amount":1000000}
                """.formatted(UUID.randomUUID());
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/api/v1/invoices/{id}/payments", invoiceId)
                            .header("Authorization", escenario.actor().bearer())
                            .header(IdempotencyService.HEADER, paymentKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(paymentBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PARTIALLY_PAID"))
                    .andExpect(jsonPath("$.paidAmount").value(1000000.0))
                    .andExpect(jsonPath("$.outstandingAmount").value(8508100.0));
        }
        assertThat(contarEnTenant(escenario.tenantId(), "select count(*) from payment_allocation where invoice_id = ?",
                UUID.fromString(invoiceId))).isEqualTo(1);

        // Nota credito parcial.
        mockMvc.perform(post("/api/v1/invoices/{id}/credit-notes", invoiceId)
                        .header("Authorization", escenario.actor().bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":"Ajuste comercial","amount":100000}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_PAID"))
                .andExpect(jsonPath("$.creditedAmount").value(100000.0))
                .andExpect(jsonPath("$.outstandingAmount").value(8408100.0));
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'CreditNoteIssued'",
                UUID.fromString(invoiceId))).isEqualTo(1);

        // Job de vencimiento con reloj controlado: la factura vence hoy y se marca al dia siguiente.
        int changed;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            changed = invoiceService.markOverdue(escenario.tenantId(), today.plusDays(1));
        }
        assertThat(changed).isEqualTo(1);
        assertThat(consultarEnTenant(escenario.tenantId(), "select status from invoice where id = ?",
                UUID.fromString(invoiceId))).isEqualTo("OVERDUE");
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'InvoiceOverdue'",
                UUID.fromString(invoiceId))).isEqualTo(1);

        // Cartera: el saldo cae en 0-30.
        mockMvc.perform(get("/api/v1/invoices/aging")
                        .param("asOf", today.plusDays(1).toString())
                        .header("Authorization", escenario.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.bucket == '0-30')].invoiceCount").value(org.hamcrest.Matchers.contains(1)))
                .andExpect(jsonPath("$[?(@.bucket == '0-30')].totalBalance").value(org.hamcrest.Matchers.contains(8408100.0)));

        // RLS: otro tenant no ve la factura.
        Escenario otro = crearEscenario("OTR");
        mockMvc.perform(get("/api/v1/invoices/{id}", invoiceId)
                        .header("Authorization", otro.actor().bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void no_factura_una_orden_no_cumplida() throws Exception {
        Escenario escenario = crearEscenario("NOF");
        String orderId = crearOrden(escenario);
        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                        .header("Authorization", escenario.actor().bearer()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/invoices")
                        .header("Authorization", escenario.actor().bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s"}
                                """.formatted(orderId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FULFILLED"));
    }

    private record Escenario(UUID tenantId, UUID partnerId, TestAuth.Actor actor) {
    }

    private Escenario crearEscenario(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        UUID tenantId = tenantService.create(new CreateTenantRequest(
                code.toUpperCase(), "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
        UUID partnerId = UUID.randomUUID();
        ejecutarEnTenant(tenantId, () -> jdbc.update("""
                INSERT INTO partner (id, tenant_id, code, legal_name, type, tier, status, credit_currency, created_at)
                VALUES (?, ?, ?, 'Partner de prueba', 'RESELLER', 'SILVER', 'ACTIVE', 'COP', now())
                """, partnerId, tenantId, "P-" + partnerId.toString().substring(0, 8)));
        ejecutarEnTenant(tenantId, () -> jdbc.update("""
                INSERT INTO credit_account (id, tenant_id, partner_id, currency, limit_amount, reserved_amount,
                                            consumed_amount, version, created_at, updated_at)
                VALUES (?, ?, ?, 'COP', 100000000, 0, 0, 0, now(), now())
                """, UUID.randomUUID(), tenantId, partnerId));
        UUID nodeId = UUID.randomUUID();
        ejecutarEnTenant(tenantId, () -> {
            jdbc.update("""
                    INSERT INTO inventory_node (id, tenant_id, code, name, type, priority, status)
                    VALUES (?, ?, 'TEST', 'Nodo test', 'WAREHOUSE', 1, 'ACTIVE')
                    """, nodeId, tenantId);
            jdbc.update("""
                    INSERT INTO stock_item (id, tenant_id, node_id, sku_id, on_hand)
                    VALUES (?, ?, ?, ?, 1000)
                    """, UUID.randomUUID(), tenantId, nodeId, SKU);
        });
        return new Escenario(tenantId, partnerId, testAuth.actorFor(tenantId, "ADMIN"));
    }

    private String crearOrden(Escenario escenario) throws Exception {
        String key = UUID.randomUUID().toString();
        String body = """
                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":2,"unitPrice":4250000,"discountAmount":510000,"taxAmount":0,"termMonths":12}]}
                """.formatted(escenario.partnerId(), SKU);
        MvcResult result = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", escenario.actor().bearer())
                        .header(IdempotencyService.HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private String crearOrdenCumplida(Escenario escenario) throws Exception {
        String orderId = crearOrden(escenario);
        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                        .header("Authorization", escenario.actor().bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{id}/allocate", orderId)
                        .header("Authorization", escenario.actor().bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{id}/fulfill", orderId)
                        .header("Authorization", escenario.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FULFILLED"));
        return orderId;
    }

    private void ejecutarEnTenant(UUID tenantId, Runnable action) {
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            action.run();
        });
    }

    private String consultarEnTenant(UUID tenantId, String sql, Object... args) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, String.class, args);
        });
    }

    private int contarEnTenant(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }
}

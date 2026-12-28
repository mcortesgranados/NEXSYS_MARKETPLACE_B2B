package com.nexsys.marketplace.logistics.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.billing.app.OrderFulfilledBillingHandler;
import com.nexsys.marketplace.inventory.app.StockReservationService;
import com.nexsys.marketplace.logistics.app.SerialService;
import com.nexsys.marketplace.ordering.app.ShipmentDeliveredHandler;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import com.nexsys.marketplace.shared.inbox.app.DeliveryOutcome;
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

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E11 sobre PostgreSQL real (WF-38 y WF-39): envio con seriales, entrega parcial, factura que dispara
 * {@code OrderFulfilled}, RMA con nota credito y con reposicion, y los rechazos de contrato.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class LogisticsPostgresTest extends AbstractPostgresTest {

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
    private StockReservationService stockReservations;

    @Autowired
    private SerialService serialService;

    @Autowired
    private ShipmentDeliveredHandler shipmentDeliveredHandler;

    @Autowired
    private OrderFulfilledBillingHandler orderFulfilledBillingHandler;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void entrega_parcial_y_total_dispara_factura_y_el_rma_repone_o_acredita() throws Exception {
        Escenario esc = crearEscenario("LOG");
        String orderId = crearOrden(esc, 2);
        confirmarYAsignar(esc, orderId);
        String lineId = lineaDe(esc, orderId);

        String serial1 = registrarSerial(esc, "SN-A-" + UUID.randomUUID());
        String serial2 = registrarSerial(esc, "SN-B-" + UUID.randomUUID());

        // --- Envio 1 con un serial: pick confirma la reserva y ship consume una unidad ---------------
        String shipment1 = crearEnvio(esc, orderId, lineId, List.of(serial1));
        mockMvc.perform(post("/api/v1/shipments/{id}/pick", shipment1).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKING"));
        assertThat(stock(esc)).isEqualTo("1000/0/2");

        mockMvc.perform(post("/api/v1/shipments/{id}/ship", shipment1).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'ShipmentDispatched'",
                UUID.fromString(shipment1))).isEqualTo(1);
        assertThat(stock(esc)).isEqualTo("999/0/1");
        assertThat(consultar(esc.tenantId(), "select status from serial where id = ?", UUID.fromString(serial1)))
                .isEqualTo("IN_TRANSIT");

        mockMvc.perform(post("/api/v1/shipments/{id}/in-transit", shipment1)
                        .header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));

        String deliverKey = UUID.randomUUID().toString();
        String deliverBody = "{\"receivedBy\":\"Ana Perez\",\"documentUrl\":\"https://docs.example/pod-1.png\"}";
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/api/v1/shipments/{id}/deliver", shipment1)
                            .header("Authorization", esc.actor().bearer())
                            .header(IdempotencyService.HEADER, deliverKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(deliverBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("DELIVERED"))
                    .andExpect(jsonPath("$.proofOfDelivery.receivedBy").value("Ana Perez"));
        }
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'ShipmentDelivered'",
                UUID.fromString(shipment1))).isEqualTo(1);
        assertThat(consultar(esc.tenantId(), "select status from serial where id = ?", UUID.fromString(serial1)))
                .isEqualTo("DELIVERED");
        assertThat(consultar(esc.tenantId(), "select coalesce(active_shipment_id::text, 'LIBRE') from serial where id = ?",
                UUID.fromString(serial1))).isEqualTo("LIBRE");

        // --- Ordering consume ShipmentDelivered: entrega parcial, sin duplicar historia --------------
        assertThat(shipmentDeliveredHandler.receive(evento(esc.tenantId(), UUID.fromString(shipment1), "ShipmentDelivered")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_FULFILLED"))
                .andExpect(jsonPath("$.lines[0].deliveredQuantity").value(1));
        int historyAfterPartial = contar(esc.tenantId(), "select count(*) from order_status_history where order_id = ?",
                UUID.fromString(orderId));
        assertThat(shipmentDeliveredHandler.receive(evento(esc.tenantId(), UUID.fromString(shipment1), "ShipmentDelivered")))
                .isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(contar(esc.tenantId(), "select count(*) from order_status_history where order_id = ?",
                UUID.fromString(orderId))).isEqualTo(historyAfterPartial);
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderPartiallyFulfilled'",
                UUID.fromString(orderId))).isEqualTo(1);

        // --- Envio 2 con el otro serial: entrega completa -> FULFILLED + factura --------------------
        String shipment2 = crearEnvio(esc, orderId, lineId, List.of(serial2));
        mockMvc.perform(post("/api/v1/shipments/{id}/pick", shipment2).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/shipments/{id}/ship", shipment2).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());
        assertThat(stock(esc)).isEqualTo("998/0/0");
        mockMvc.perform(post("/api/v1/shipments/{id}/in-transit", shipment2).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/shipments/{id}/deliver", shipment2)
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receivedBy\":\"Luis Gomez\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));

        assertThat(shipmentDeliveredHandler.receive(evento(esc.tenantId(), UUID.fromString(shipment2), "ShipmentDelivered")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", esc.actor().bearer()))
                .andExpect(jsonPath("$.status").value("FULFILLED"))
                .andExpect(jsonPath("$.lines[0].deliveredQuantity").value(2));
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderFulfilled'",
                UUID.fromString(orderId))).isEqualTo(1);

        // --- Billing consume OrderFulfilled: factura automatica, idempotente ------------------------
        assertThat(orderFulfilledBillingHandler.receive(evento(esc.tenantId(), UUID.fromString(orderId), "OrderFulfilled")))
                .isEqualTo(DeliveryOutcome.PROCESSED);
        assertThat(orderFulfilledBillingHandler.receive(evento(esc.tenantId(), UUID.fromString(orderId), "OrderFulfilled")))
                .isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(contar(esc.tenantId(), "select count(*) from invoice where order_id = ?", UUID.fromString(orderId)))
                .isEqualTo(1);
        assertThat(consultar(esc.tenantId(), "select status from invoice where order_id = ?", UUID.fromString(orderId)))
                .isEqualTo("ISSUED");
        assertThat(consultar(esc.tenantId(), "select subtotal::text from invoice where order_id = ?", UUID.fromString(orderId)))
                .isEqualTo("2000.0000");
        String invoiceId = consultar(esc.tenantId(), "select id::text from invoice where order_id = ?", UUID.fromString(orderId));

        // --- RMA 1: SCRAP con nota credito de 1000 --------------------------------------------------
        String rma1 = crearRma(esc, lineId, 1, "Equipo danado en transito", serial1, "1000");
        mockMvc.perform(post("/api/v1/rmas/{id}/approve", rma1).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        String receiveKey = UUID.randomUUID().toString();
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/api/v1/rmas/{id}/receive", rma1)
                            .header("Authorization", esc.actor().bearer())
                            .header(IdempotencyService.HEADER, receiveKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resolution\":\"SCRAP\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CREDITED"))
                    .andExpect(jsonPath("$.resolution").value("SCRAP"))
                    .andExpect(jsonPath("$.creditNoteId").isNotEmpty());
        }
        assertThat(contar(esc.tenantId(), "select count(*) from credit_note where invoice_id = ?", UUID.fromString(invoiceId)))
                .isEqualTo(1);
        assertThat(consultar(esc.tenantId(), "select amount::text from credit_note where invoice_id = ?", UUID.fromString(invoiceId)))
                .isEqualTo("1000.0000");
        assertThat(consultar(esc.tenantId(), "select status from serial where id = ?", UUID.fromString(serial1)))
                .isEqualTo("SCRAPPED");
        // Segundo receive con otra clave: la maquina de estados responde 409 y no acredita dos veces.
        mockMvc.perform(post("/api/v1/rmas/{id}/receive", rma1)
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resolution\":\"SCRAP\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        assertThat(contar(esc.tenantId(), "select count(*) from credit_note where invoice_id = ?", UUID.fromString(invoiceId)))
                .isEqualTo(1);
        // Aun no se devolvio todo lo entregado: la orden sigue FULFILLED.
        assertThat(consultar(esc.tenantId(), "select status from sales_order where id = ?", UUID.fromString(orderId)))
                .isEqualTo("FULFILLED");

        // --- RMA 2: RESTOCK repone stock y completa la devolucion total -> RETURNED -----------------
        String rma2 = crearRma(esc, lineId, 1, "Sobra mercancia", serial2, null);
        mockMvc.perform(post("/api/v1/rmas/{id}/approve", rma2).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/rmas/{id}/receive", rma2)
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resolution\":\"RESTOCK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolution").value("RESTOCK"));
        assertThat(stock(esc)).isEqualTo("999/0/0");
        assertThat(contar(esc.tenantId(), "select count(*) from stock_movement where movement_type = 'RETURN' and reference_id = ?",
                UUID.fromString(rma2))).isEqualTo(1);
        assertThat(consultar(esc.tenantId(), "select status from serial where id = ?", UUID.fromString(serial2)))
                .isEqualTo("RETURNED");
        // Repetir la recepcion con otra clave no repone dos veces: 409 y el stock sigue igual.
        mockMvc.perform(post("/api/v1/rmas/{id}/receive", rma2)
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resolution\":\"RESTOCK\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        assertThat(stock(esc)).isEqualTo("999/0/0");

        assertThat(consultar(esc.tenantId(), "select status from sales_order where id = ?", UUID.fromString(orderId)))
                .isEqualTo("RETURNED");
        assertThat(contar(esc.tenantId(), "select count(*) from shipment where order_id = ? and status = 'RETURNED'",
                UUID.fromString(orderId))).isEqualTo(2);
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RmaCompleted'",
                UUID.fromString(rma1))).isEqualTo(1);
        assertThat(contar(esc.tenantId(), "select count(*) from outbox_event where aggregate_id = ? and event_type = 'RmaRequested'",
                UUID.fromString(rma2))).isEqualTo(1);

        // --- RLS: otro tenant no ve el envio ---------------------------------------------------------
        Escenario otro = crearEscenario("OTR");
        mockMvc.perform(get("/api/v1/shipments/{id}", shipment1).header("Authorization", otro.actor().bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void un_serial_no_puede_viajar_en_dos_envios_activos() throws Exception {
        Escenario esc = crearEscenario("SER");
        String orderId = crearOrden(esc, 2);
        confirmarYAsignar(esc, orderId);
        String lineId = lineaDe(esc, orderId);
        String serial = registrarSerial(esc, "SN-UNICO-" + UUID.randomUUID());

        String shipmentA = crearEnvio(esc, orderId, lineId, List.of(serial));

        mockMvc.perform(post("/api/v1/shipments")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(envioBody(orderId, lineId, List.of(serial), "DEP-2")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(contar(esc.tenantId(), "select count(*) from shipment where order_id = ?", UUID.fromString(orderId)))
                .isEqualTo(1);
        // El envio A sigue siendo el dueno del serial; cancelarlo lo libera para reasignar.
        mockMvc.perform(post("/api/v1/shipments/{id}/cancel", shipmentA)
                        .header("Authorization", esc.actor().bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Error de armado\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(consultar(esc.tenantId(), "select coalesce(active_shipment_id::text, 'LIBRE') from serial where id = ?",
                UUID.fromString(serial))).isEqualTo("LIBRE");
        mockMvc.perform(post("/api/v1/shipments")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(envioBody(orderId, lineId, List.of(serial), "DEP-3")))
                .andExpect(status().isCreated());
    }

    @Test
    void despachar_sin_reserva_confirmada_devuelve_409() throws Exception {
        Escenario esc = crearEscenario("RES");
        String orderId = crearOrden(esc, 1);
        confirmarYAsignar(esc, orderId);
        String lineId = lineaDe(esc, orderId);
        String reservationId = reservaDe(esc, orderId);
        String serial = registrarSerial(esc, "SN-RES-" + UUID.randomUUID());

        String shipment = crearEnvio(esc, orderId, lineId, List.of(serial));
        mockMvc.perform(post("/api/v1/shipments/{id}/pick", shipment).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());

        // La reserva confirmada se libera: el despacho ya no puede consumirla.
        enTenant(esc.tenantId(), () -> {
            stockReservations.release(UUID.fromString(reservationId));
            return null;
        });
        mockMvc.perform(post("/api/v1/shipments/{id}/ship", shipment).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        assertThat(consultar(esc.tenantId(), "select status from shipment where id = ?", UUID.fromString(shipment)))
                .isEqualTo("PICKING");
        assertThat(consultar(esc.tenantId(), "select status from serial where id = ?", UUID.fromString(serial)))
                .isEqualTo("IN_STOCK");
    }

    @Test
    void cancelar_una_orden_despachada_devuelve_order_already_shipped() throws Exception {
        Escenario esc = crearEscenario("CAN");
        String orderId = crearOrden(esc, 1);
        confirmarYAsignar(esc, orderId);
        String lineId = lineaDe(esc, orderId);
        String serial = registrarSerial(esc, "SN-CAN-" + UUID.randomUUID());

        String shipment = crearEnvio(esc, orderId, lineId, List.of(serial));
        mockMvc.perform(post("/api/v1/shipments/{id}/pick", shipment).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/shipments/{id}/ship", shipment).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderId).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_ALREADY_SHIPPED"));
        assertThat(consultar(esc.tenantId(), "select status from sales_order where id = ?", UUID.fromString(orderId)))
                .isEqualTo("ALLOCATED");
    }

    @Test
    void rma_de_una_linea_sin_entregas_devuelve_409() throws Exception {
        Escenario esc = crearEscenario("RMA");
        String orderId = crearOrden(esc, 1);
        confirmarYAsignar(esc, orderId);
        String lineId = lineaDe(esc, orderId);

        mockMvc.perform(post("/api/v1/rmas")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderLineId\":\"%s\",\"quantity\":1,\"reason\":\"No llego\"}".formatted(lineId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(contar(esc.tenantId(), "select count(*) from rma where order_id = ?", UUID.fromString(orderId)))
                .isZero();
    }

    @Test
    void un_usuario_sin_permiso_de_logistica_no_escribe_envios() throws Exception {
        Escenario esc = crearEscenario("PER");
        String orderId = crearOrden(esc, 1);
        confirmarYAsignar(esc, orderId);
        String lineId = lineaDe(esc, orderId);
        String serial = registrarSerial(esc, "SN-PER-" + UUID.randomUUID());
        TestAuth.Actor vendedor = testAuth.actorFor(esc.tenantId(), "SALES");

        mockMvc.perform(post("/api/v1/shipments")
                        .header("Authorization", vendedor.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(envioBody(orderId, lineId, List.of(serial), "DEP-PER")))
                .andExpect(status().isForbidden());
        // SALES tiene shipment:read: puede consultar la lista.
        mockMvc.perform(get("/api/v1/shipments").header("Authorization", vendedor.bearer()))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------------------------------------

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

    private String crearOrden(Escenario esc, int quantity) throws Exception {
        String body = """
                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":%d,"unitPrice":1000,"discountAmount":0,"taxAmount":0}]}
                """.formatted(esc.partnerId(), SKU, quantity);
        MvcResult result = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private void confirmarYAsignar(Escenario esc, String orderId) throws Exception {
        mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{id}/allocate", orderId).header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk());
    }

    private String lineaDe(Escenario esc, String orderId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/orders/{id}", orderId)
                        .header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("lines").get(0).path("id").asText();
    }

    private String reservaDe(Escenario esc, String orderId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/orders/{id}", orderId)
                        .header("Authorization", esc.actor().bearer()))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("lines").get(0)
                .path("reservationId").asText();
    }

    private String registrarSerial(Escenario esc, String number) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/serials")
                        .header("Authorization", esc.actor().bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":\"%s\",\"serialNumber\":\"%s\"}".formatted(SKU, number)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_STOCK"))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private String envioBody(String orderId, String lineId, List<String> serialIds, String carrier) {
        String serials = serialIds.stream().map(id -> "\"" + id + "\"").reduce((a, b) -> a + "," + b).orElse("");
        return """
                {"orderId":"%s","carrier":"%s","trackingNumber":"GUIA-%s","lines":[{"orderLineId":"%s","serialIds":[%s]}]}
                """.formatted(orderId, carrier, UUID.randomUUID().toString().substring(0, 8), lineId, serials);
    }

    private String crearEnvio(Escenario esc, String orderId, String lineId, List<String> serialIds) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/shipments")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(envioBody(orderId, lineId, serialIds, "DHL")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private String crearRma(Escenario esc, String lineId, int quantity, String reason, String serialId,
                            String creditAmount) throws Exception {
        String credit = creditAmount == null ? "" : ",\"creditAmount\":" + creditAmount;
        String serial = serialId == null ? "" : ",\"serialId\":\"" + serialId + "\"";
        String body = """
                {"orderLineId":"%s","quantity":%d,"reason":"%s"%s%s}
                """.formatted(lineId, quantity, reason, serial, credit);
        MvcResult result = mockMvc.perform(post("/api/v1/rmas")
                        .header("Authorization", esc.actor().bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    /** on_hand / reserved / allocated del SKU de prueba. */
    private String stock(Escenario esc) {
        return consultar(esc.tenantId(),
                "select on_hand::text || '/' || reserved::text || '/' || allocated::text from stock_item where sku_id = ?",
                SKU);
    }

    private EventEnvelope evento(UUID tenant, UUID aggregateId, String eventType) {
        Map<String, Object> row = enTenant(tenant, () -> jdbc.queryForMap(
                "select id, tenant_id, aggregate_type, aggregate_id, aggregate_version, event_type, event_version, "
                        + "correlation_id, causation_id, occurred_at from outbox_event "
                        + "where tenant_id = ? and aggregate_id = ? and event_type = ? order by occurred_at desc limit 1",
                tenant, aggregateId, eventType));
        String payload = enTenant(tenant, () -> jdbc.queryForObject(
                "select payload from outbox_event where id = ?", String.class, row.get("id")));
        Object occurred = row.get("occurred_at");
        Instant occurredAt = occurred instanceof OffsetDateTime offset ? offset.toInstant()
                : ((Timestamp) occurred).toInstant();
        return new EventEnvelope((UUID) row.get("id"), (UUID) row.get("tenant_id"), (String) row.get("aggregate_type"),
                (UUID) row.get("aggregate_id"), ((Number) row.get("aggregate_version")).intValue(),
                (String) row.get("event_type"), ((Number) row.get("event_version")).intValue(),
                (String) row.get("correlation_id"), (UUID) row.get("causation_id"), payload, occurredAt);
    }

    private void ejecutarEnTenant(UUID tenantId, Runnable action) {
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            action.run();
        });
    }

    private <T> T enTenant(UUID tenantId, Supplier<T> action) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
            return transactions.execute(status -> action.get());
        }
    }

    private String consultar(UUID tenantId, String sql, Object... args) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, String.class, args);
        });
    }

    private int contar(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }
}

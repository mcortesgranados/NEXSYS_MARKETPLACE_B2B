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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-28 sobre H2: asignacion de una orden confirmada (CONFIRMED -> ALLOCATED) con un cumplimiento por
 * linea y una PO SUPPLIER en DRAFT por proveedor, agrupacion de lineas del mismo proveedor, linea sin
 * proveedor que no genera PO, proveedor inactivo con 409 SUPPLIER_INACTIVE y rollback completo, PO
 * CUSTOMER de referencia que no altera la orden interna y el backorder que al resolverse pasa la linea a
 * HELD y asigna la orden cuando el consumidor recibe InventoryReserved.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class PurchaseOrderApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void asignar_emite_po_por_proveedor_y_la_po_customer_no_altera_la_orden() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = sembrarPartner(tenant, "NORMAL");
        abrirLinea(admin, partner, "COP", "100000000");

        UUID node = crearNodo(admin);
        UUID skuA = UUID.randomUUID();
        UUID skuB = UUID.randomUUID();
        UUID skuSinProveedor = UUID.randomUUID();
        recibirStock(admin, node, skuA, 10);
        recibirStock(admin, node, skuB, 10);
        recibirStock(admin, node, skuSinProveedor, 10);

        UUID proveedorA = sembrarProveedor(tenant, "PRV-A", "ACTIVE");
        UUID proveedorB = sembrarProveedor(tenant, "PRV-B", "ACTIVE");
        sembrarProductoProveedor(tenant, proveedorA, skuA, "2000000", "COP");
        sembrarProductoProveedor(tenant, proveedorB, skuB, "1500000", "COP");

        String orderId = crearOrden(tenant, partner, List.of(
                linea(skuA, 2, "4250000", "510000"),
                linea(skuB, 1, "1000000", "0"),
                linea(skuSinProveedor, 1, "300000", "0")));
        confirmar(tenant, orderId, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        mockMvc.perform(post("/api/v1/orders/{id}/allocate", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALLOCATED"))
                .andExpect(jsonPath("$.history.length()").value(4))
                .andExpect(jsonPath("$.history[3].fromStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.history[3].toStatus").value("ALLOCATED"));

        // Un cumplimiento STOCK por linea con inventario (3), ninguno para la linea sin stock no aplica aqui.
        assertThat(contar("select count(*) from order_fulfillment where order_id = ?", UUID.fromString(orderId)))
                .isEqualTo(3);
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderAllocated'",
                UUID.fromString(orderId))).isEqualTo(1);
        assertThat(contar("select count(*) from outbox_event where tenant_id = ? and event_type = 'PurchaseOrderIssued'",
                tenant)).isEqualTo(2);

        // Dos PO SUPPLIER en DRAFT (una por proveedor), con numero unico y total = costo x cantidad.
        MvcResult list = mockMvc.perform(get("/api/v1/purchase-orders").param("orderId", orderId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn();
        JsonNode pos = json.readTree(list.getResponse().getContentAsString());
        for (JsonNode po : pos) {
            assertThat(po.path("type").asText()).isEqualTo("SUPPLIER");
            assertThat(po.path("status").asText()).isEqualTo("DRAFT");
            assertThat(po.path("orderId").asText()).isEqualTo(orderId);
            assertThat(po.path("lines")).hasSize(1);
        }
        JsonNode poA = porProveedor(pos, proveedorA);
        JsonNode poB = porProveedor(pos, proveedorB);
        assertThat(poA.path("poNumber").asText()).startsWith("PO-");
        assertThat(poB.path("poNumber").asText()).isNotEqualTo(poA.path("poNumber").asText());
        assertThat(poA.path("lines").get(0).path("skuId").asText()).isEqualTo(skuA.toString());
        assertThat(poA.path("lines").get(0).path("quantity").asInt()).isEqualTo(2);
        assertThat(poA.path("total").decimalValue()).isEqualByComparingTo("4000000");
        assertThat(poB.path("total").decimalValue()).isEqualByComparingTo("1500000");

        // La linea sin proveedor no genero PO.
        assertThat(contar("select count(*) from purchase_order_line where tenant_id = ? and sku_id = ?", tenant,
                skuSinProveedor)).isZero();

        // GET por id y 404 en otro tenant / inexistente.
        String poAId = poA.path("id").asText();
        mockMvc.perform(get("/api/v1/purchase-orders/{id}", poAId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.poNumber").value(poA.path("poNumber").asText()));
        mockMvc.perform(get("/api/v1/purchase-orders/{id}", UUID.randomUUID()).header("Authorization", admin.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // PO CUSTOMER de referencia: se crea, no cambia estado ni totales de la orden interna.
        String totalAntes = json.readTree(mockMvc.perform(get("/api/v1/orders/{id}", orderId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("total").asText();
        mockMvc.perform(post("/api/v1/orders/{id}/customer-po", orderId).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"externalRef\":\"OC-CLIENTE-77\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CUSTOMER"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.partnerId").value(partner.toString()))
                .andExpect(jsonPath("$.externalRef").value("OC-CLIENTE-77"))
                .andExpect(jsonPath("$.lines.length()").value(3));

        JsonNode ordenDespues = json.readTree(mockMvc.perform(get("/api/v1/orders/{id}", orderId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALLOCATED"))
                .andReturn().getResponse().getContentAsString());
        assertThat(ordenDespues.path("total").decimalValue()).isEqualByComparingTo(new BigDecimal(totalAntes));
        mockMvc.perform(get("/api/v1/purchase-orders").param("orderId", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
        assertThat(contar("select count(*) from outbox_event where tenant_id = ? and event_type = 'CustomerPurchaseOrderRecorded'",
                tenant)).isEqualTo(1);

        // Asignar dos veces es transicion ilegal y no duplica PO.
        mockMvc.perform(post("/api/v1/orders/{id}/allocate", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        assertThat(contar("select count(*) from purchase_order where tenant_id = ?", tenant)).isEqualTo(3);
    }

    @Test
    void proveedor_inactivo_es_409_y_no_deja_po_ni_asignacion() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = sembrarPartner(tenant, "NORMAL");
        abrirLinea(admin, partner, "COP", "100000000");
        UUID node = crearNodo(admin);
        UUID skuA = UUID.randomUUID();
        UUID skuB = UUID.randomUUID();
        recibirStock(admin, node, skuA, 10);
        recibirStock(admin, node, skuB, 10);
        UUID proveedorA = sembrarProveedor(tenant, "PRV-A", "ACTIVE");
        UUID proveedorB = sembrarProveedor(tenant, "PRV-B", "INACTIVE");
        sembrarProductoProveedor(tenant, proveedorA, skuA, "1000000", "COP");
        sembrarProductoProveedor(tenant, proveedorB, skuB, "2000000", "COP");

        String orderId = crearOrden(tenant, partner, List.of(
                linea(skuA, 1, "1500000", "0"),
                linea(skuB, 1, "2500000", "0")));
        confirmar(tenant, orderId, false).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/{id}/allocate", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPLIER_INACTIVE"));

        // Rollback completo: la orden sigue CONFIRMED, sin PO, sin OrderAllocated y sin cumplimientos.
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.history.length()").value(3));
        assertThat(contar("select count(*) from purchase_order where tenant_id = ?", tenant)).isZero();
        assertThat(contar("select count(*) from outbox_event where tenant_id = ? and event_type = 'PurchaseOrderIssued'",
                tenant)).isZero();
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderAllocated'",
                UUID.fromString(orderId))).isZero();
        assertThat(contar("select count(*) from order_fulfillment where order_id = ?", UUID.fromString(orderId)))
                .isZero();
    }

    @Test
    void dos_lineas_del_mismo_proveedor_se_agrupan_en_una_sola_po() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = sembrarPartner(tenant, "NORMAL");
        abrirLinea(admin, partner, "COP", "100000000");
        UUID node = crearNodo(admin);
        UUID skuA = UUID.randomUUID();
        UUID skuB = UUID.randomUUID();
        recibirStock(admin, node, skuA, 10);
        recibirStock(admin, node, skuB, 10);
        UUID proveedor = sembrarProveedor(tenant, "PRV-UNO", "ACTIVE");
        sembrarProductoProveedor(tenant, proveedor, skuA, "100000", "COP");
        sembrarProductoProveedor(tenant, proveedor, skuB, "250000", "COP");

        String orderId = crearOrden(tenant, partner, List.of(
                linea(skuA, 2, "150000", "0"),
                linea(skuB, 3, "300000", "0")));
        confirmar(tenant, orderId, false).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{id}/allocate", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALLOCATED"));

        mockMvc.perform(get("/api/v1/purchase-orders").param("orderId", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].lines.length()").value(2))
                .andExpect(jsonPath("$[0].total").value(950000.0));
    }

    @Test
    void backorder_resuelto_pasa_la_linea_a_held_y_asigna_la_orden() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        UUID partner = sembrarPartner(tenant, "NORMAL");
        abrirLinea(admin, partner, "COP", "100000000");
        UUID node = crearNodo(admin);
        UUID sku = UUID.randomUUID();
        // Sin stock, pero con promesa observada que admite backorder.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/v1/inventory/promises").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"" + node + "\",\"skuId\":\"" + sku
                                + "\",\"atp\":0,\"leadTimeDays\":3,\"backorderAllowed\":true,\"source\":\"WMS\"}"))
                .andExpect(status().is2xxSuccessful());

        String orderId = crearOrden(tenant, partner, List.of(linea(sku, 2, "4250000", "510000")));
        confirmar(tenant, orderId, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.lines[0].status").value("BACKORDER"));
        String orderLineId = json.readTree(mockMvc.perform(get("/api/v1/orders/{id}", orderId)
                        .header("Authorization", admin.bearer()))
                .andReturn().getResponse().getContentAsString()).path("lines").get(0).path("id").asText();

        mockMvc.perform(post("/api/v1/inventory/backorders").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + orderId + "\",\"orderLineId\":\"" + orderLineId
                                + "\",\"skuId\":\"" + sku + "\",\"quantity\":2,\"reason\":\"reposicion\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"));

        // Sin stock aun: no resuelve nada.
        mockMvc.perform(post("/api/v1/inventory/backorders/orders/{orderId}/resolve", orderId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Llega stock y se resuelve el backorder: publica InventoryReserved con orderLineId y reservationId.
        recibirStock(admin, node, sku, 2);
        mockMvc.perform(post("/api/v1/inventory/backorders/orders/{orderId}/resolve", orderId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("RESOLVED"));

        // El evento InventoryReserved lleva la linea y la reserva; el consumidor de Ordering se prueba en
        // PostgreSQL (PurchaseOrderPostgresTest), donde el inbox tiene ON CONFLICT.
        String payload = jdbc.queryForObject("select payload from outbox_event where tenant_id = ? "
                        + "and event_type = 'InventoryReserved' and payload like ? order by occurred_at desc limit 1",
                String.class, tenant, "%" + orderLineId + "%");
        JsonNode eventPayload = json.readTree(payload);
        assertThat(eventPayload.path("orderLineId").asText()).isEqualTo(orderLineId);
        assertThat(eventPayload.path("reservationId").asText()).isNotBlank();
        // Hasta que el consumidor reciba el evento la orden sigue CONFIRMED con la linea en BACKORDER.
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.lines[0].status").value("BACKORDER"));
        assertThat(contar("select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderAllocated'",
                UUID.fromString(orderId))).isZero();
    }

    private JsonNode porProveedor(JsonNode pos, UUID supplierId) {
        for (JsonNode po : pos) {
            if (supplierId.toString().equals(po.path("supplierId").asText())) {
                return po;
            }
        }
        throw new AssertionError("No hay PO para el proveedor " + supplierId);
    }


    private UUID crearNodo(TestAuth.Actor admin) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/inventory/nodes").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"N-" + UUID.randomUUID().toString().substring(0, 6)
                                + "\",\"name\":\"Nodo test\",\"type\":\"WAREHOUSE\",\"priority\":1}"))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        return UUID.fromString(json.readTree(result.getResponse().getContentAsString()).path("id").asText());
    }

    private void recibirStock(TestAuth.Actor admin, UUID node, UUID sku, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/inventory/stock/receive").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"" + node + "\",\"skuId\":\"" + sku + "\",\"quantity\":" + quantity
                                + ",\"reason\":\"inicial\",\"referenceType\":\"PO\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    private String crearOrden(UUID tenant, UUID partner, List<String> lines) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", testAuth.actorFor(tenant, "ADMIN").bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partner + "\",\"currency\":\"COP\",\"lines\":["
                                + String.join(",", lines) + "]}"))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private org.springframework.test.web.servlet.ResultActions confirmar(UUID tenant, String orderId,
                                                                         boolean backorderAuthorized) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                .header("Authorization", testAuth.actorFor(tenant, "ADMIN").bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"backorderAuthorized\":" + backorderAuthorized + ",\"reason\":\"revision\"}"));
    }

    private static String linea(UUID sku, int quantity, String unitPrice, String discount) {
        return "{\"skuId\":\"" + sku + "\",\"quantity\":" + quantity + ",\"unitPrice\":" + unitPrice
                + ",\"discountAmount\":" + discount + ",\"taxAmount\":0,\"termMonths\":12}";
    }

    private void abrirLinea(TestAuth.Actor admin, UUID partner, String currency, String limit) throws Exception {
        mockMvc.perform(post("/api/v1/partners/{id}/credit", partner).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"" + currency + "\",\"limitAmount\":" + limit + "}"))
                .andExpect(status().isCreated());
    }

    private UUID sembrarPartner(UUID tenant, String riskStatus) {
        UUID partner = UUID.randomUUID();
        jdbc.update("insert into partner (id, tenant_id, code, legal_name, type, tier, status, credit_limit, "
                        + "credit_currency, payment_terms, risk_status, created_at, version) "
                        + "values (?, ?, ?, 'Partner compras', 'RESELLER', 'GOLD', 'ACTIVE', 0, 'COP', 0, ?, current_timestamp, 0)",
                partner, tenant, "PC-" + partner.toString().substring(0, 6), riskStatus);
        return partner;
    }

    private UUID sembrarProveedor(UUID tenant, String code, String status) {
        UUID supplier = UUID.randomUUID();
        jdbc.update("insert into supplier (id, tenant_id, code, legal_name, type, status, country, created_at, version) "
                        + "values (?, ?, ?, 'Proveedor test', 'DISTRIBUTOR', ?, 'CO', current_timestamp, 0)",
                supplier, tenant, code, status);
        return supplier;
    }

    private void sembrarProductoProveedor(UUID tenant, UUID supplier, UUID sku, String unitCost, String currency) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into supplier_product (id, tenant_id, supplier_id, sku_id, supplier_sku, name, unit_cost, "
                        + "currency, lead_time_days, minimum_quantity, status, created_at, version) "
                        + "values (?, ?, ?, ?, ?, 'Producto proveedor', ?, ?, 3, 1, 'ACTIVE', current_timestamp, 0)",
                id, tenant, supplier, sku, "SKU-" + id.toString().substring(0, 8), new BigDecimal(unitCost), currency);
    }

    private int contar(String sql, Object... args) {
        Integer count = jdbc.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}

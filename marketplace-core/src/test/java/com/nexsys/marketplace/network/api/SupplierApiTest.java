package com.nexsys.marketplace.network.api;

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-06 sobre H2: proveedores, catalogo con costos y ordenes a proveedor. Incluye el test de contrato
 * JSON del paquete: la respuesta que consume el reseller ({@code GET /api/v1/suppliers}) no contiene
 * {@code unitCost}, {@code supplierSku} ni {@code leadTimeDays}; y un proveedor {@code INACTIVE}
 * responde {@code 409 SUPPLIER_INACTIVE} a la orden a proveedor.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class SupplierApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void registra_proveedor_y_producto_con_costo_y_deja_auditoria() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String supplierId = crearProveedor(admin, "SUP-01");

        mockMvc.perform(post("/api/v1/suppliers/{id}/products", supplierId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(producto("SKU-PROV-1", "Switch 48 puertos", "1250.50", "USD", 7, 10)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplierSku").value("SKU-PROV-1"))
                .andExpect(jsonPath("$.unitCost").value(1250.50))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.leadTimeDays").value(7))
                .andExpect(jsonPath("$.minimumQuantity").value(10))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'SupplierRegistered'",
                Integer.class, tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'SupplierProductAdded'",
                Integer.class, tenant)).isEqualTo(1);

        // Duplicados: codigo de proveedor y SKU de proveedor -> 409 CONFLICT.
        mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(proveedor("SUP-01")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mockMvc.perform(post("/api/v1/suppliers/{id}/products", supplierId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(producto("SKU-PROV-1", "Otro nombre", "10.00", "USD", 1, 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void la_vista_del_reseller_no_contiene_unit_cost_ni_supplier_sku_ni_lead_time() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor reseller = testAuth.actorFor(tenant, "RESELLER");
        String supplierId = crearProveedor(admin, "SUP-02");
        mockMvc.perform(post("/api/v1/suppliers/{id}/products", supplierId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(producto("SKU-INTERNO-9", "Router empresarial", "980.00", "USD", 12, 5)))
                .andExpect(status().isCreated());

        MvcResult view = mockMvc.perform(get("/api/v1/suppliers").header("Authorization", reseller.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("SUP-02"))
                .andExpect(jsonPath("$[0].products[0].name").value("Router empresarial"))
                .andExpect(jsonPath("$[0].products[0].status").value("ACTIVE"))
                .andReturn();
        String body = view.getResponse().getContentAsString();
        assertThat(body).doesNotContain("unitCost", "supplierSku", "leadTimeDays", "SKU-INTERNO-9", "980");

        // El catalogo con costos es interno: el reseller no lo ve.
        mockMvc.perform(get("/api/v1/suppliers/{id}/products", supplierId)
                        .header("Authorization", reseller.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(post("/api/v1/suppliers/{id}/products", supplierId)
                        .header("Authorization", reseller.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(producto("SKU-RESELLER", "No permitido", "1.00", "USD", 1, 1)))
                .andExpect(status().isForbidden());
    }

    @Test
    void proveedor_inactivo_responde_409_supplier_inactive_a_la_orden_a_proveedor() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String supplierId = crearProveedor(admin, "SUP-03");

        // Activo: la orden a proveedor se crea en DRAFT.
        mockMvc.perform(post("/api/v1/suppliers/{id}/purchase-orders", supplierId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"USD\",\"total\":12500.00,\"requestedDate\":\"2027-01-15\",\"externalRef\":\"PO-1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.supplierId").value(supplierId));

        mockMvc.perform(post("/api/v1/suppliers/{id}/deactivate", supplierId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.deactivatedAt").isNotEmpty());

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'SupplierDeactivated' and aggregate_id = ?",
                Integer.class, tenant, UUID.fromString(supplierId))).isEqualTo(1);

        mockMvc.perform(post("/api/v1/suppliers/{id}/purchase-orders", supplierId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"USD\",\"total\":10.00}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPLIER_INACTIVE"));

        mockMvc.perform(post("/api/v1/suppliers/{id}/products", supplierId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(producto("SKU-INACTIVO", "Producto", "1.00", "USD", 1, 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPLIER_INACTIVE"));

        // Desactivar dos veces: 409 ILLEGAL_STATE_TRANSITION.
        mockMvc.perform(post("/api/v1/suppliers/{id}/deactivate", supplierId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    void proveedor_de_otro_tenant_es_404() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        TestAuth.Actor adminA = testAuth.actorFor(tenantA, "ADMIN");
        TestAuth.Actor adminB = testAuth.actorFor(tenantB, "ADMIN");
        String supplierId = crearProveedor(adminA, "SUP-04");

        mockMvc.perform(get("/api/v1/suppliers/{id}/products", supplierId).header("Authorization", adminB.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/v1/suppliers/{id}/deactivate", supplierId).header("Authorization", adminB.bearer()))
                .andExpect(status().isNotFound());
    }

    private String crearProveedor(TestAuth.Actor actor, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(proveedor(code)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asText();
    }

    private static String proveedor(String code) {
        return """
                {"code":"%s","legalName":"Proveedor %s S.A.S.","type":"DISTRIBUTOR","country":"CO","taxId":"900123456"}
                """.formatted(code, code);
    }

    private static String producto(String supplierSku, String name, String unitCost, String currency, int leadTime,
                                   int minQty) {
        return """
                {"supplierSku":"%s","name":"%s","unitCost":%s,"currency":"%s","leadTimeDays":%d,"minimumQuantity":%d}
                """.formatted(supplierSku, name, unitCost, currency, leadTime, minQty);
    }
}

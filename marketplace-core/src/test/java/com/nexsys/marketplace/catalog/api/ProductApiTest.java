package com.nexsys.marketplace.catalog.api;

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-10 sobre H2: alta de producto (catalogo, fabricante activo, categoria del catalogo), SKU con
 * atributos normalizados ({@code sku_attribute_value}), outbox {@code SkuCreated}/{@code SkuUpdated}/
 * {@code ProductArchived}, {@code 409 CONCURRENT_MODIFICATION} por version obsoleta, {@code 422}
 * {@code SUBSCRIPTION_TERM_REQUIRED} y {@code BUNDLE_CYCLE} directo y transitivo, documentos,
 * equivalencias, archivado y acceso por rol/tenant. La RLS va en {@code ProductPostgresTest}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class ProductApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void producto_sku_con_atributos_normalizados_outbox_y_auditoria() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String catalogId = crearCatalogo(admin);
        String categoryId = crearCategoria(admin, catalogId, "Portátiles");
        crearAtributo(admin, catalogId, "ram_gb", "Memoria RAM", "NUMBER", "GB");
        crearAtributo(admin, catalogId, "storage_gb", "Almacenamiento", "NUMBER", "GB");
        crearAtributo(admin, catalogId, "form_factor", "Formato", "ENUM", null);

        // Producto DRAFT.
        MvcResult created = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","manufacturerId":"%s","categoryId":"%s","type":"HARDWARE",
                                 "name":"Laptop 14","description":"Portatil corporativo 14 pulgadas"}
                                """.formatted(catalogId, manufacturerId, categoryId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.type").value("HARDWARE"))
                .andExpect(jsonPath("$.catalogId").value(catalogId))
                .andExpect(jsonPath("$.skus.length()").value(0))
                .andExpect(jsonPath("$.bundles.length()").value(0))
                .andExpect(jsonPath("$.publishedAt").doesNotExist())
                .andReturn();
        String productId = read(created).path("id").asText();

        // SKU con atributos: se normalizan y se guardan en sku_attribute_value.
        MvcResult skuResult = mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"lap-14-16-512","name":"Laptop 14 16GB 512GB","uom":"unit",
                                 "taxCategory":"standard",
                                 "attributes":{"ram_gb":16,"storage_gb":"512.0","form_factor":"Convertible"}}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.skuCode").value("LAP-14-16-512"))
                .andExpect(jsonPath("$.uom").value("UNIT"))
                .andExpect(jsonPath("$.taxCategory").value("STANDARD"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.attributes.ram_gb").value(16))
                .andExpect(jsonPath("$.attributeValues.length()").value(3))
                .andExpect(jsonPath("$.attributeValues[*].normalizedValue", hasItem("16")))
                .andExpect(jsonPath("$.attributeValues[*].normalizedValue", hasItem("512")))
                .andExpect(jsonPath("$.attributeValues[*].normalizedValue", hasItem("convertible")))
                .andExpect(jsonPath("$.attributeValues[*].code", hasItem("ram_gb")))
                .andReturn();
        String skuId = read(skuResult).path("id").asText();

        assertThat(jdbc.queryForObject(
                "select count(*) from sku_attribute_value where tenant_id = ? and sku_id = ?",
                Integer.class, tenant, UUID.fromString(skuId))).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "select normalized_value from sku_attribute_value where tenant_id = ? and sku_id = ? and attribute_id = "
                        + "(select id from product_attribute where tenant_id = ? and code = 'storage_gb')",
                String.class, tenant, UUID.fromString(skuId), tenant)).isEqualTo("512");
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'SkuCreated' and aggregate_id = ?",
                Integer.class, tenant, UUID.fromString(skuId))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action in ('ProductCreated', 'SkuCreated')",
                Integer.class, tenant)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'SkuCreated' and resource_id = ?",
                Integer.class, tenant, UUID.fromString(skuId))).isEqualTo(1);

        // Codigo duplicado en el tenant.
        mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"LAP-14-16-512","name":"Repetido"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Atributo desconocido y valor no normalizable: 400 VALIDATION_FAILED.
        mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"lap-14-gpu","name":"Laptop con GPU","attributes":{"gpu":"RTX"}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"lap-14-mal","name":"Laptop mal","attributes":{"ram_gb":"muchisima"}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // Suscripcion sin plazo: 422 SUBSCRIPTION_TERM_REQUIRED.
        mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"lap-sub","name":"Suscripcion","licenseType":"SUBSCRIPTION"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_TERM_REQUIRED"));

        // Producto CLOUD: todo SKU exige termMonths (aunque no declare licencia).
        String cloudId = crearProducto(admin, catalogId, manufacturerId, "CLOUD", "Correo cloud");
        mockMvc.perform(post("/api/v1/products/{id}/skus", cloudId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"cld-seat","name":"Puesto cloud"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_TERM_REQUIRED"));
        mockMvc.perform(post("/api/v1/products/{id}/skus", cloudId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"cld-seat-12","name":"Puesto cloud anual","licenseType":"SUBSCRIPTION","termMonths":12}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.termMonths").value(12))
                .andExpect(jsonPath("$.licenseType").value("SUBSCRIPTION"));

        // Detalle y listado con filtros.
        mockMvc.perform(get("/api/v1/products/{id}", productId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus.length()").value(1))
                .andExpect(jsonPath("$.skus[0].skuCode").value("LAP-14-16-512"));
        mockMvc.perform(get("/api/v1/products").param("manufacturerId", manufacturerId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/api/v1/products").param("status", "DRAFT").param("categoryId", categoryId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Laptop 14"));

        // Fabricante inexistente: 400; catalogo o categoria ajenos: 404.
        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","manufacturerId":"%s","type":"HARDWARE","name":"Sin fabricante"}
                                """.formatted(catalogId, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","manufacturerId":"%s","categoryId":"%s","type":"HARDWARE","name":"Categoria ajena"}
                                """.formatted(catalogId, manufacturerId, UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void editar_sku_con_version_obsoleta_es_409_y_reemplazar_atributos() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String catalogId = crearCatalogo(admin);
        crearAtributo(admin, catalogId, "ram_gb", "Memoria RAM", "NUMBER", "GB");
        String productId = crearProducto(admin, catalogId, manufacturerId, "HARDWARE", "Laptop 15");
        String skuId = crearSku(admin, productId, "lap-15-8", "Laptop 15 8GB", "{\"ram_gb\":8}");

        // Edicion con la version vigente (0): cambia el nombre y reemplaza los atributos.
        mockMvc.perform(put("/api/v1/skus/{id}", skuId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Laptop 15 16GB","uom":"unit","attributes":{"ram_gb":16},"version":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Laptop 15 16GB"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.attributeValues.length()").value(1))
                .andExpect(jsonPath("$.attributeValues[0].normalizedValue").value("16"));
        assertThat(jdbc.queryForObject(
                "select count(*) from sku_attribute_value where tenant_id = ? and sku_id = ? and normalized_value = '8'",
                Integer.class, tenant, UUID.fromString(skuId))).isZero();

        // Version obsoleta: 409 CONCURRENT_MODIFICATION con Retry-After.
        mockMvc.perform(put("/api/v1/skus/{id}", skuId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Laptop 15 v3","version":0}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"))
                .andExpect(result -> assertThat(result.getResponse().getHeader("Retry-After")).isEqualTo("1"));

        // Sin attributes (nulo) se conservan los actuales; la version vigente es 1.
        mockMvc.perform(put("/api/v1/skus/{id}", skuId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Laptop 15 v3","version":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Laptop 15 v3"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.attributeValues.length()").value(1))
                .andExpect(jsonPath("$.attributes.ram_gb").value(16));

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'SkuUpdated'",
                Integer.class, tenant)).isEqualTo(2);

        // Activar un SKU ya activo es 409; archivarlo y querer activarlo despues, tambien.
        mockMvc.perform(post("/api/v1/skus/{id}/activate", skuId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        mockMvc.perform(post("/api/v1/skus/{id}/archive", skuId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        mockMvc.perform(post("/api/v1/skus/{id}/activate", skuId).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action in ('SkuUpdated', 'SkuArchived')",
                Integer.class, tenant)).isEqualTo(3);
    }

    @Test
    void bundles_con_ciclo_documentos_equivalencias_archivado_y_acceso() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID otroTenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor adminOtro = testAuth.actorFor(otroTenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String catalogId = crearCatalogo(admin);
        String p1 = crearProducto(admin, catalogId, manufacturerId, "HARDWARE", "Laptop 14");
        String p2 = crearProducto(admin, catalogId, manufacturerId, "HARDWARE", "Docking station");
        String p3 = crearProducto(admin, catalogId, manufacturerId, "HARDWARE", "Monitor 27");
        String s1 = crearSku(admin, p1, "lap-14-bundle", "Laptop 14 kit", null);
        String s2 = crearSku(admin, p2, "dock-usb-c", "Dock USB-C", null);
        String s3 = crearSku(admin, p3, "mon-27", "Monitor 27 4K", null);

        // Bundle de P1.
        MvcResult b1 = mockMvc.perform(post("/api/v1/products/{id}/bundles", p1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kit Laptop\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andReturn();
        String bundle1 = read(b1).path("id").asText();
        mockMvc.perform(post("/api/v1/products/{id}/bundles", p1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kit Laptop\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Directo: un SKU del propio producto.
        mockMvc.perform(post("/api/v1/bundles/{id}/items", bundle1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":\"" + s1 + "\",\"quantity\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUNDLE_CYCLE"));

        // Otro producto: se agrega; el duplicado es 409.
        mockMvc.perform(post("/api/v1/bundles/{id}/items", bundle1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":\"" + s2 + "\",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuId").value(s2))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
        mockMvc.perform(post("/api/v1/bundles/{id}/items", bundle1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":\"" + s2 + "\",\"quantity\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Transitivo: P1 → P2 (bundle de P1 con SKU de P2), P2 → P3 (bundle de P2 con SKU de P3);
        // anadir el SKU de P1 al bundle de P3 cerraria el ciclo.
        String bundle2 = crearBundle(admin, p2, "Kit Dock");
        mockMvc.perform(post("/api/v1/bundles/{id}/items", bundle2)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":\"" + s3 + "\",\"quantity\":1}"))
                .andExpect(status().isOk());
        String bundle3 = crearBundle(admin, p3, "Kit Monitor");
        mockMvc.perform(post("/api/v1/bundles/{id}/items", bundle3)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":\"" + s1 + "\",\"quantity\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUNDLE_CYCLE"));

        mockMvc.perform(get("/api/v1/products/{id}", p1).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bundles.length()").value(1))
                .andExpect(jsonPath("$.bundles[0].items.length()").value(1));

        // Documentos.
        mockMvc.perform(post("/api/v1/products/{id}/documents", p1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"DATASHEET","url":"https://docs.example.test/laptop14.pdf","version":"1.0","validFrom":"2026-01-01"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("DATASHEET"))
                .andExpect(jsonPath("$.version").value("1.0"));
        mockMvc.perform(post("/api/v1/products/{id}/documents", p1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"MANUAL","url":"ftp://docs.example.test/manual.pdf"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // Equivalencias.
        mockMvc.perform(post("/api/v1/skus/{id}/equivalences", s1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"equivalentSkuId\":\"" + s2 + "\",\"type\":\"ALTERNATIVE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("ALTERNATIVE"))
                .andExpect(jsonPath("$.equivalentSkuId").value(s2));
        mockMvc.perform(post("/api/v1/skus/{id}/equivalences", s1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"equivalentSkuId\":\"" + s2 + "\",\"type\":\"ALTERNATIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mockMvc.perform(post("/api/v1/skus/{id}/equivalences", s1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"equivalentSkuId\":\"" + s1 + "\",\"type\":\"UPGRADE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(get("/api/v1/skus/{id}/equivalences", s1).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // Archivado del producto: outbox ProductArchived y audit; despues no acepta SKU nuevos.
        mockMvc.perform(post("/api/v1/products/{id}/archive", p1).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'ProductArchived' and aggregate_id = ?",
                Integer.class, tenant, UUID.fromString(p1))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ProductArchived'",
                Integer.class, tenant)).isEqualTo(1);
        mockMvc.perform(post("/api/v1/products/{id}/archive", p1).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        mockMvc.perform(post("/api/v1/products/{id}/skus", p1)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skuCode":"lap-arch","name":"No entra"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        // RBAC: SALES lee y no escribe; VIEWER lee.
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        TestAuth.Actor viewer = testAuth.actorFor(tenant, "VIEWER");
        mockMvc.perform(get("/api/v1/products").header("Authorization", sales.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","manufacturerId":"%s","type":"HARDWARE","name":"No permitido"}
                                """.formatted(catalogId, manufacturerId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/products/{id}", p1).header("Authorization", viewer.bearer()))
                .andExpect(status().isOk());

        // Otro tenant: 404 en todo.
        mockMvc.perform(get("/api/v1/products/{id}", p1).header("Authorization", adminOtro.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/products/{id}/skus", p1)
                        .header("Authorization", adminOtro.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuCode\":\"intrusa\",\"name\":\"Intrusa\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/skus/{id}/equivalences", s1)
                        .header("Authorization", adminOtro.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"equivalentSkuId\":\"" + s2 + "\",\"type\":\"ALTERNATIVE\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/products").header("Authorization", adminOtro.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String crearFabricante(TestAuth.Actor actor) throws Exception {
        String code = "MFR-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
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

    private String crearCatalogo(TestAuth.Actor actor) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/catalogs")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Catálogo de productos\",\"defaultCurrency\":\"COP\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearCategoria(TestAuth.Actor actor, String catalogId, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private void crearAtributo(TestAuth.Actor actor, String catalogId, String code, String name, String type,
                               String unit) throws Exception {
        String unitJson = unit == null ? "" : ",\"unit\":\"" + unit + "\"";
        mockMvc.perform(post("/api/v1/attributes")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","code":"%s","name":"%s","type":"%s"%s,"filterable":true}
                                """.formatted(catalogId, code, name, type, unitJson)))
                .andExpect(status().isCreated());
    }

    private String crearProducto(TestAuth.Actor actor, String catalogId, String manufacturerId, String type,
                                 String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","manufacturerId":"%s","type":"%s","name":"%s"}
                                """.formatted(catalogId, manufacturerId, type, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearSku(TestAuth.Actor actor, String productId, String skuCode, String name, String attributesJson)
            throws Exception {
        String attrs = attributesJson == null ? "" : ",\"attributes\":" + attributesJson;
        MvcResult result = mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuCode\":\"" + skuCode + "\",\"name\":\"" + name + "\"" + attrs + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearBundle(TestAuth.Actor actor, String productId, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products/{id}/bundles", productId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }
}

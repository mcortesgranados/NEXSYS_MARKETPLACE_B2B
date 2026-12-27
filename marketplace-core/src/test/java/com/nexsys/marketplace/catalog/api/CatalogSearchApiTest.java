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
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-11 sobre H2: publicacion ({@code DRAFT → PUBLISHED}, outbox {@code ProductPublished}, {@code 409
 * PRODUCT_WITHOUT_ACTIVE_SKU}, categoria {@code INACTIVE} y archivado) y busqueda
 * {@code GET /api/v1/catalog/search} con elegibilidad por partner (autorizacion WF-05 + contrato WF-08),
 * filtros por texto, atributos normalizados, categoria y fabricante, facetas solo del conjunto elegible y
 * {@code eligibleCount}. La RLS y el rendimiento van en las pruebas de PostgreSQL.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class CatalogSearchApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void publicar_exige_sku_activo_y_categoria_activa_y_deja_outbox_y_auditoria() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String catalogId = crearCatalogo(admin);
        String portatiles = crearCategoria(admin, catalogId, "Portátiles", null);
        String laptops = crearCategoria(admin, catalogId, "Laptops", portatiles);
        crearAtributo(admin, catalogId, "ram_gb", "Memoria RAM", "NUMBER", true);
        crearAtributo(admin, catalogId, "storage_gb", "Almacenamiento", "NUMBER", true);

        // Sin SKU activo: 409 PRODUCT_WITHOUT_ACTIVE_SKU.
        String sinSku = crearProducto(admin, catalogId, manufacturerId, portatiles, "Portátil sin SKU");
        mockMvc.perform(post("/api/v1/products/{id}/publish", sinSku).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_WITHOUT_ACTIVE_SKU"));

        // Con SKU activo: 200 PUBLISHED, publishedAt, outbox y auditoria.
        String conSku = crearProducto(admin, catalogId, manufacturerId, portatiles, "Portátil Nexsys 14");
        crearSku(admin, conSku, "nex-lap14-16-512", "Laptop 16GB 512GB", "{\"ram_gb\":16,\"storage_gb\":512}");
        mockMvc.perform(post("/api/v1/products/{id}/publish", conSku).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.publishedAt").isNotEmpty())
                .andExpect(jsonPath("$.skus[0].status").value("ACTIVE"));
        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'ProductPublished' and aggregate_id = ?",
                Integer.class, tenant, UUID.fromString(conSku))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ProductPublished' and resource_id = ?",
                Integer.class, tenant, UUID.fromString(conSku))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from product where id = ?", String.class,
                UUID.fromString(conSku))).isEqualTo("PUBLISHED");
        String searchText = jdbc.queryForObject("select search_text from product where id = ?", String.class,
                UUID.fromString(conSku));
        assertThat(searchText).contains("portatil nexsys 14").contains("laptop 16gb 512gb")
                .contains("ram gb 16").contains("storage gb 512");

        // Ya publicado: 409 ILLEGAL_STATE_TRANSITION.
        mockMvc.perform(post("/api/v1/products/{id}/publish", conSku).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        // Categoria INACTIVE: 409 ILLEGAL_STATE_TRANSITION (Laptops no tiene productos publicados).
        String enLaptops = crearProducto(admin, catalogId, manufacturerId, laptops, "Portátil gama alta");
        crearSku(admin, enLaptops, "nex-lap14-pro", "Laptop 32GB 1024GB", "{\"ram_gb\":32,\"storage_gb\":1024}");
        mockMvc.perform(post("/api/v1/categories/{id}/deactivate", laptops).header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/products/{id}/publish", enLaptops).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        assertThat(jdbc.queryForObject("select status from product where id = ?", String.class,
                UUID.fromString(enLaptops))).isEqualTo("DRAFT");

        // Producto archivado: 409 ILLEGAL_STATE_TRANSITION.
        String archivado = crearProducto(admin, catalogId, manufacturerId, portatiles, "Portátil archivado");
        crearSku(admin, archivado, "nex-lap-arch", "Laptop archivada", null);
        mockMvc.perform(post("/api/v1/products/{id}/archive", archivado).header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/products/{id}/publish", archivado).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        // RBAC y tenant: SALES no publica (403); otro tenant no ve el producto (404).
        String borrador = crearProducto(admin, catalogId, manufacturerId, portatiles, "Portátil borrador");
        crearSku(admin, borrador, "nex-lap-draft", "Laptop borrador", null);
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        mockMvc.perform(post("/api/v1/products/{id}/publish", borrador).header("Authorization", sales.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        TestAuth.Actor otroAdmin = testAuth.actorFor(UUID.randomUUID(), "ADMIN");
        mockMvc.perform(post("/api/v1/products/{id}/publish", borrador).header("Authorization", otroAdmin.bearer()))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ProductPublished'",
                Integer.class, tenant)).isEqualTo(1);
    }

    @Test
    void busqueda_devuelve_solo_sku_autorizados_con_filtros_facetas_y_eligible_count() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String f1 = crearFabricante(admin);
        String f2 = crearFabricante(admin);
        String partner = crearPartner(admin, "CO", "ENTERPRISE");
        autorizar(admin, f1, partner, "CO", "ENTERPRISE");
        crearContratoActivo(admin, partner, f1);

        String catalogId = crearCatalogo(admin);
        String portatiles = crearCategoria(admin, catalogId, "Portátiles", null);
        String laptops = crearCategoria(admin, catalogId, "Laptops", portatiles);
        String servidores = crearCategoria(admin, catalogId, "Servidores", null);
        crearAtributo(admin, catalogId, "ram_gb", "Memoria RAM", "NUMBER", true);
        crearAtributo(admin, catalogId, "storage_gb", "Almacenamiento", "NUMBER", true);
        crearAtributo(admin, catalogId, "form_factor", "Formato", "ENUM", true);
        crearAtributo(admin, catalogId, "garantia_years", "Garantia en anios", "NUMBER", false);

        // Producto 1: fabricante autorizado, publicado, con atributos.
        String p1 = crearProductoEn(admin, catalogId, f1, laptops, "Portátil Nexsys 14");
        crearSku(admin, p1, "nex-lap14-16-512", "Laptop 16GB 512GB",
                "{\"ram_gb\":16,\"storage_gb\":512,\"form_factor\":\"Convertible\",\"garantia_years\":3}");
        publicar(admin, p1);
        // Producto 2: mismo fabricante, otra RAM.
        String p2 = crearProductoEn(admin, catalogId, f1, laptops, "Portátil Nexsys 14 Pro");
        crearSku(admin, p2, "nex-lap14-pro-32", "Laptop 32GB 1024GB",
                "{\"ram_gb\":32,\"storage_gb\":1024,\"form_factor\":\"Laptop\"}");
        publicar(admin, p2);
        // Producto 3: fabricante SIN autorizacion, publicado: nunca aparece.
        String p3 = crearProductoEn(admin, catalogId, f2, laptops, "Portátil Otro 16");
        crearSku(admin, p3, "otro-lap-16-512", "Laptop 16GB 512GB", "{\"ram_gb\":16,\"storage_gb\":512}");
        publicar(admin, p3);
        // Producto 4: autorizado pero en DRAFT: no aparece.
        String p4 = crearProductoEn(admin, catalogId, f1, servidores, "Servidor Nexsys 2U");
        crearSku(admin, p4, "nex-srv-2u", "Servidor 2U 64GB", "{\"ram_gb\":64}");
        // Producto 5: autorizado y publicado en otra categoria (Servidores).
        String p5 = crearProductoEn(admin, catalogId, f1, servidores, "Servidor Nexsys 4U");
        crearSku(admin, p5, "nex-srv-4u", "Servidor 4U 128GB", "{\"ram_gb\":128}");
        publicar(admin, p5);

        // Texto "portátil 16 512": solo p1 (p2 no tiene 16/512; f2 queda fuera por elegibilidad).
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .param("q", "Portátil 16 512").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuCode").value("NEX-LAP14-16-512"))
                .andExpect(jsonPath("$.items[0].productName").value("Portátil Nexsys 14"))
                .andExpect(jsonPath("$.items[0].categoryName").value("Laptops"))
                .andExpect(jsonPath("$.items[0].manufacturerId").value(f1))
                .andExpect(jsonPath("$.items[0].attributes.ram_gb").value("16"))
                .andExpect(jsonPath("$.items[0].attributes.storage_gb").value("512"))
                .andExpect(jsonPath("$.items[0].attributes.form_factor").value("convertible"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.eligibleCount").value(3))
                .andExpect(jsonPath("$.facets.ram_gb['16']").value(1))
                .andExpect(jsonPath("$.facets.storage_gb['512']").value(1))
                .andExpect(jsonPath("$.facets.form_factor.convertible").value(1))
                .andExpect(jsonPath("$.facets.garantia_years").doesNotExist());

        // Sin filtros: los tres SKU de f1 (p1, p2, p5); p3 (f2) y p4 (DRAFT) fuera; facetas del conjunto elegible.
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[*].productName", not(hasItem("Portátil Otro 16"))))
                .andExpect(jsonPath("$.items[*].productName", not(hasItem("Servidor Nexsys 2U"))))
                .andExpect(jsonPath("$.items[0].productName").value("Portátil Nexsys 14"))
                .andExpect(jsonPath("$.items[*].skuCode", containsInAnyOrder(
                        "NEX-LAP14-16-512", "NEX-LAP14-PRO-32", "NEX-SRV-4U")))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.eligibleCount").value(3))
                .andExpect(jsonPath("$.facets.ram_gb['16']").value(1))
                .andExpect(jsonPath("$.facets.ram_gb['32']").value(1))
                .andExpect(jsonPath("$.facets.ram_gb['128']").value(1))
                .andExpect(jsonPath("$.facets.ram_gb['64']").doesNotExist());

        // attrs: AND de atributos normalizados; 512.0 -> 512 y Convertible -> convertible.
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .param("attrs", "ram_gb=16,storage_gb=512.0").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuCode").value("NEX-LAP14-16-512"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.eligibleCount").value(3));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .param("attrs", "form_factor=Convertible").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuCode").value("NEX-LAP14-16-512"));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .param("attrs", "ram_gb=32").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuCode").value("NEX-LAP14-PRO-32"));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .param("attrs", "ram_gb=8").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.eligibleCount").value(3))
                .andExpect(jsonPath("$.facets").isEmpty());

        // Categoria: el padre incluye el subarbol; otra categoria vacia.
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("categoryId", portatiles)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.facets.ram_gb['16']").value(1))
                .andExpect(jsonPath("$.facets.ram_gb['32']").value(1));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("categoryId", servidores)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuCode").value("NEX-SRV-4U"));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("categoryId", laptops)
                        .param("manufacturerId", f2).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0));

        // Paginacion: size 1, pagina 1.
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("size", "1")
                        .param("page", "1").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.page").value(1));

        // Partner sin autorizacion: 200 con conjunto vacio, no 403.
        String sinAutorizacion = crearPartner(admin, "CO", "ENTERPRISE");
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", sinAutorizacion)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.eligibleCount").value(0))
                .andExpect(jsonPath("$.facets").isEmpty());
        // Partner con autorizacion pero sin contrato activo: tambien vacio.
        String soloAutorizacion = crearPartner(admin, "CO", "ENTERPRISE");
        autorizar(admin, f1, soloAutorizacion, "CO", "ENTERPRISE");
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", soloAutorizacion)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.eligibleCount").value(0));
        // Partner con autorizacion de otro territorio: vacio.
        String otroTerritorio = crearPartner(admin, "PE", "ENTERPRISE");
        autorizar(admin, f1, otroTerritorio, "CO", "ENTERPRISE");
        crearContratoActivo(admin, otroTerritorio, f1);
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", otroTerritorio)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.eligibleCount").value(0));

        // Errores de entrada y de recurso.
        mockMvc.perform(get("/api/v1/catalog/search").header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("attrs", "ram_gb")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("page", "-1")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("size", "500")
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("categoryId", UUID.randomUUID().toString())
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", UUID.randomUUID().toString())
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // RBAC: RESELLER, VIEWER y SALES leen (catalog:read); sin token, 401; otro tenant no ve al partner.
        TestAuth.Actor reseller = testAuth.actorFor(tenant, "RESELLER");
        TestAuth.Actor viewer = testAuth.actorFor(tenant, "VIEWER");
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", reseller.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", viewer.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner))
                .andExpect(status().isUnauthorized());
        TestAuth.Actor otroAdmin = testAuth.actorFor(UUID.randomUUID(), "ADMIN");
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", otroAdmin.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void revocar_la_autorizacion_o_terminar_el_contrato_vacia_la_busqueda() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String partner = crearPartner(admin, "CO", "ENTERPRISE");
        String authorizationId = autorizar(admin, manufacturerId, partner, "CO", "ENTERPRISE");
        String contractId = crearContratoActivo(admin, partner, manufacturerId);
        String catalogId = crearCatalogo(admin);
        String categoria = crearCategoria(admin, catalogId, "Portátiles", null);
        crearAtributo(admin, catalogId, "ram_gb", "Memoria RAM", "NUMBER", true);
        String productId = crearProductoEn(admin, catalogId, manufacturerId, categoria, "Portátil Nexsys 14");
        crearSku(admin, productId, "nex-lap14-16", "Laptop 16GB", "{\"ram_gb\":16}");
        publicar(admin, productId);

        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.eligibleCount").value(1));

        // Terminar el contrato: el fabricante deja de ser elegible en la siguiente busqueda.
        mockMvc.perform(post("/api/v1/contracts/{id}/terminate", contractId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.eligibleCount").value(0))
                .andExpect(jsonPath("$.facets").isEmpty());

        // Nuevo contrato activo: vuelve a ver; revocar la autorizacion lo deja fuera otra vez.
        crearContratoActivo(admin, partner, manufacturerId);
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
        mockMvc.perform(delete("/api/v1/manufacturers/{id}/authorizations/{authorizationId}", manufacturerId,
                        authorizationId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.eligibleCount").value(0));
    }

    @Test
    void busqueda_por_sku_id_devuelve_solo_ese_sku_y_vacio_si_no_es_elegible() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String partner = crearPartner(admin, "CO", "ENTERPRISE");
        autorizar(admin, manufacturerId, partner, "CO", "ENTERPRISE");
        crearContratoActivo(admin, partner, manufacturerId);
        String catalogId = crearCatalogo(admin);
        String categoria = crearCategoria(admin, catalogId, "Portátiles", null);
        crearAtributo(admin, catalogId, "ram_gb", "Memoria RAM", "NUMBER", true);
        String p1 = crearProducto(admin, catalogId, manufacturerId, categoria, "Portátil A");
        String sku1 = crearSku(admin, p1, "sku-a-16", "Laptop A 16GB", "{\"ram_gb\":16}");
        publicar(admin, p1);
        String p2 = crearProducto(admin, catalogId, manufacturerId, categoria, "Portátil B");
        crearSku(admin, p2, "sku-b-32", "Laptop B 32GB", "{\"ram_gb\":32}");
        publicar(admin, p2);

        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("skuId", sku1)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuId").value(sku1))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.eligibleCount").value(2));
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner)
                        .param("skuId", UUID.randomUUID().toString()).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.facets").isEmpty());

        // SKU de un fabricante no autorizado: no se expone ni pidiendolo por skuId.
        String otro = crearFabricante(admin);
        String p3 = crearProducto(admin, catalogId, otro, categoria, "Portátil C");
        String sku3 = crearSku(admin, p3, "sku-c-16", "Laptop C 16GB", "{\"ram_gb\":16}");
        publicar(admin, p3);
        mockMvc.perform(get("/api/v1/catalog/search").param("partnerId", partner).param("skuId", sku3)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }
    private JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String sufijo() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private String crearFabricante(TestAuth.Actor actor) throws Exception {
        String code = "MFR-" + sufijo();
        MvcResult result = mockMvc.perform(post("/api/v1/manufacturers")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","legalName":"Fabricante %s","brandName":"Marca %s","country":"CO",
                                 "website":"https://example.test","programs":[{"code":"PARTNER","name":"Programa de partners",
                                 "tier":"GOLD","validFrom":"2020-01-01","validTo":"2099-12-31"}]}
                                """.formatted(code, code, code)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearPartner(TestAuth.Actor actor, String territory, String segment) throws Exception {
        String code = "P-" + sufijo();
        MvcResult result = mockMvc.perform(post("/api/v1/partners")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","legalName":"Partner %s","type":"RESELLER","tier":"GOLD",
                                 "creditLimit":5000000,"creditCurrency":"COP","territory":"%s","segment":"%s",
                                 "paymentTerms":30}
                                """.formatted(code, code, territory, segment)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String autorizar(TestAuth.Actor actor, String manufacturerId, String partnerId, String territory,
                             String segment) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/manufacturers/{id}/authorizations", manufacturerId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","authorizationType":"RESELLER","territory":"%s","segment":"%s",
                                 "validFrom":"2020-01-01","validTo":"2099-12-31"}
                                """.formatted(partnerId, territory, segment)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearContratoActivo(TestAuth.Actor actor, String partnerId, String manufacturerId)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/contracts")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","manufacturerId":"%s","code":"CTR-%s","type":"FRAMEWORK","currency":"COP",
                                 "validFrom":"2020-01-01","validTo":"2099-12-31","paymentTerms":30,"creditLimit":1000000,
                                 "autoRenew":false}
                                """.formatted(partnerId, manufacturerId, sufijo())))
                .andExpect(status().isCreated())
                .andReturn();
        String contractId = read(result).path("id").asText();
        mockMvc.perform(post("/api/v1/contracts/{id}/rules", contractId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ruleType":"DISCOUNT","scope":"MANUFACTURER","value":{"percent":5},"priority":100,"stackable":true}
                                """))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/contracts/{id}/activate", contractId).header("Authorization", actor.bearer()))
                .andExpect(status().isOk());
        return contractId;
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

    private String crearCategoria(TestAuth.Actor actor, String catalogId, String name, String parentId)
            throws Exception {
        String parent = parentId == null ? "" : ",\"parentId\":\"" + parentId + "\"";
        MvcResult result = mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"" + parent + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private void crearAtributo(TestAuth.Actor actor, String catalogId, String code, String name, String type,
                               boolean filterable) throws Exception {
        mockMvc.perform(post("/api/v1/attributes")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","code":"%s","name":"%s","type":"%s","filterable":%s}
                                """.formatted(catalogId, code, name, type, filterable)))
                .andExpect(status().isCreated());
    }

    private String crearProductoEn(TestAuth.Actor actor, String catalogId, String manufacturerId, String categoryId,
                                   String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","manufacturerId":"%s","categoryId":"%s","type":"HARDWARE","name":"%s"}
                                """.formatted(catalogId, manufacturerId, categoryId, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearProducto(TestAuth.Actor actor, String catalogId, String manufacturerId, String categoryId,
                                 String name) throws Exception {
        return crearProductoEn(actor, catalogId, manufacturerId, categoryId, name);
    }

    private String crearSku(TestAuth.Actor actor, String productId, String skuCode, String name,
                            String attributesJson) throws Exception {
        String attributes = attributesJson == null ? "" : ",\"attributes\":" + attributesJson;
        MvcResult result = mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuCode\":\"" + skuCode + "\",\"name\":\"" + name + "\"" + attributes + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private void publicar(TestAuth.Actor actor, String productId) throws Exception {
        mockMvc.perform(post("/api/v1/products/{id}/publish", productId).header("Authorization", actor.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
    }
}

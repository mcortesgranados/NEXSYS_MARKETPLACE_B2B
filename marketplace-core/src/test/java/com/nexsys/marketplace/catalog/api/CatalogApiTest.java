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

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-09 sobre H2: alta de catalogo con outbox y auditoria, arbol de categorias con path materializado,
 * {@code 422 CATEGORY_CYCLE} al mover a un descendiente, recalculo del subarbol, {@code 409} al
 * desactivar una categoria con productos publicados, atributos por catalogo y acceso por rol/tenant.
 * La RLS de las tres tablas se prueba en {@code CatalogPostgresTest}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class CatalogApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void catalogo_categorias_y_atributos_con_outbox_auditoria_y_path_materializado() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        MvcResult created = mockMvc.perform(post("/api/v1/catalogs")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Catálogo Corporativo\",\"defaultCurrency\":\"cop\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Catálogo Corporativo"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.defaultCurrency").value("COP"))
                .andExpect(jsonPath("$.defaultLocale").value("es-CO"))
                .andReturn();
        String catalogId = read(created).path("id").asText();

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'CatalogCreated'",
                Integer.class, tenant)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'CatalogCreated' and resource_id = ?",
                Integer.class, tenant, UUID.fromString(catalogId))).isEqualTo(1);

        // Nombre duplicado.
        mockMvc.perform(post("/api/v1/catalogs")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Catálogo Corporativo\",\"defaultCurrency\":\"USD\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Raiz e hija: la hija cuelga del path de la raiz.
        MvcResult rootResult = mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Portátiles\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.path").value("portatiles"))
                .andExpect(jsonPath("$.parentId").doesNotExist())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        String rootId = read(rootResult).path("id").asText();

        mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Laptops Pro\",\"parentId\":\"" + rootId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.path").value("portatiles/laptops-pro"))
                .andExpect(jsonPath("$.parentId").value(rootId));

        // Mismo slug en la raiz: 409.
        mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"portátiles\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Padre inexistente: 404.
        mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hija\",\"parentId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'CategoryCreated'",
                Integer.class, tenant)).isEqualTo(2);

        // Listado ordenado por path.
        mockMvc.perform(get("/api/v1/catalogs/{id}/categories", catalogId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].path").value("portatiles"))
                .andExpect(jsonPath("$[1].path").value("portatiles/laptops-pro"));

        mockMvc.perform(get("/api/v1/catalogs").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(catalogId));

        // Atributos por catalogo.
        mockMvc.perform(post("/api/v1/attributes")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","code":"RAM_GB","name":"Memoria RAM","type":"NUMBER",
                                 "unit":"GB","filterable":true}
                                """.formatted(catalogId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("ram_gb"))
                .andExpect(jsonPath("$.type").value("NUMBER"))
                .andExpect(jsonPath("$.unit").value("GB"))
                .andExpect(jsonPath("$.filterable").value(true));

        mockMvc.perform(post("/api/v1/attributes")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","code":"ram_gb","name":"RAM","type":"NUMBER"}
                                """.formatted(catalogId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        mockMvc.perform(post("/api/v1/attributes")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","code":"mal codigo","name":"Malo","type":"NUMBER"}
                                """.formatted(catalogId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/attributes").param("catalogId", catalogId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code").value("ram_gb"));
        mockMvc.perform(get("/api/v1/attributes").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'ProductAttributeDefined'",
                Integer.class, tenant)).isEqualTo(1);
    }

    @Test
    void mover_recalcula_el_subarbol_y_un_ciclo_es_422() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String catalogId = crearCatalogo(admin, "Catálogo Árbol");
        String a = crearCategoria(admin, catalogId, "Portátiles", null);
        String b = crearCategoria(admin, catalogId, "Laptops", a);
        String c = crearCategoria(admin, catalogId, "Pro", b);
        String s = crearCategoria(admin, catalogId, "Servidores", null);
        String p = crearCategoria(admin, catalogId, "Pro", null);

        // El destino es descendiente de la categoria que se mueve: 422 CATEGORY_CYCLE.
        mockMvc.perform(post("/api/v1/categories/{id}/move", a)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":\"" + c + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATEGORY_CYCLE"));
        mockMvc.perform(post("/api/v1/categories/{id}/move", b)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":\"" + c + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATEGORY_CYCLE"));
        mockMvc.perform(post("/api/v1/categories/{id}/move", a)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":\"" + a + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATEGORY_CYCLE"));
        assertThat(pathDe(a)).isEqualTo("portatiles");

        // Mover Laptops bajo Servidores: cambia su path y el de su hija Pro.
        mockMvc.perform(post("/api/v1/categories/{id}/move", b)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":\"" + s + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.path").value("servidores/laptops"))
                .andExpect(jsonPath("$.parentId").value(s));
        assertThat(pathDe(b)).isEqualTo("servidores/laptops");
        assertThat(pathDe(c)).isEqualTo("servidores/laptops/pro");
        assertThat(pathDe(a)).isEqualTo("portatiles");

        // Mover Pro a la raiz choca con la raiz Pro existente: 409.
        mockMvc.perform(post("/api/v1/categories/{id}/move", c)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Mover Portatiles bajo Laptops y luego Laptops a la raiz: el subarbol se recalcula dos veces.
        mockMvc.perform(post("/api/v1/categories/{id}/move", a)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":\"" + b + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.path").value("servidores/laptops/portatiles"));
        mockMvc.perform(post("/api/v1/categories/{id}/move", b)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.path").value("laptops"))
                .andExpect(jsonPath("$.parentId").doesNotExist());
        assertThat(pathDe(c)).isEqualTo("laptops/pro");
        assertThat(pathDe(a)).isEqualTo("laptops/portatiles");

        // Ahora Portatiles es descendiente de Laptops: mover Laptops bajo Portatiles es ciclo.
        mockMvc.perform(post("/api/v1/categories/{id}/move", b)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":\"" + a + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATEGORY_CYCLE"));

        // Mover a la raiz una raiz no cambia nada y responde 200.
        mockMvc.perform(post("/api/v1/categories/{id}/move", p)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.path").value("pro"));

        assertThat(p).isNotBlank();
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'CategoryMoved'",
                Integer.class, tenant)).isGreaterThanOrEqualTo(4);
    }

    @Test
    void categoria_inactiva_no_se_desactiva_con_productos_publicados_y_el_acceso_se_respeta() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID otroTenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor adminOtro = testAuth.actorFor(otroTenant, "ADMIN");
        String catalogId = crearCatalogo(admin, "Catálogo Riesgo");
        String root = crearCategoria(admin, catalogId, "Portátiles", null);

        // Desactivar y reactivar.
        mockMvc.perform(post("/api/v1/categories/{id}/deactivate", root).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        mockMvc.perform(post("/api/v1/categories/{id}/deactivate", root).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        // Una categoria INACTIVE no admite subcategorias nuevas.
        mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hija\",\"parentId\":\"" + root + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        mockMvc.perform(post("/api/v1/categories/{id}/activate", root).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(post("/api/v1/categories/{id}/activate", root).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));

        // Con un producto PUBLISHED en la categoria, desactivarla es 409.
        jdbc.update("""
                insert into product (id, tenant_id, catalog_id, manufacturer_id, category_id, type, status, name,
                                     description, created_at, updated_at, version, search_text)
                values (?, ?, ?, ?, ?, 'HARDWARE', 'PUBLISHED', 'Laptop 14', null, ?, ?, 0, 'laptop 14')
                """, UUID.randomUUID(), tenant, UUID.fromString(catalogId), UUID.randomUUID(), UUID.fromString(root),
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
        mockMvc.perform(post("/api/v1/categories/{id}/deactivate", root).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
        assertThat(jdbc.queryForObject("select status from category where id = ?", String.class,
                UUID.fromString(root))).isEqualTo("ACTIVE");

        // RBAC: SALES lee (catalog:read) pero no escribe (403 FORBIDDEN); VIEWER lee.
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        TestAuth.Actor viewer = testAuth.actorFor(tenant, "VIEWER");
        mockMvc.perform(get("/api/v1/catalogs").header("Authorization", sales.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/catalogs")
                        .header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"No permitido\",\"defaultCurrency\":\"COP\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/categories/" + root).header("Authorization", viewer.bearer()))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(get("/api/v1/attributes").header("Authorization", viewer.bearer()))
                .andExpect(status().isOk());

        // Mover una categoria ajena es 404; moverla en el tenant propio sigue siendo posible.
        mockMvc.perform(post("/api/v1/categories/{id}/move", root)
                        .header("Authorization", adminOtro.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        // Otro tenant: el catalogo y sus categorias son 404.
        mockMvc.perform(get("/api/v1/catalogs/{id}/categories", catalogId).header("Authorization", adminOtro.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", adminOtro.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Intrusa\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/categories/{id}/deactivate", root).header("Authorization", adminOtro.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/attributes").param("catalogId", catalogId)
                        .header("Authorization", adminOtro.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/attributes")
                        .header("Authorization", adminOtro.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","code":"ram_gb","name":"RAM","type":"NUMBER"}
                                """.formatted(catalogId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/catalogs").header("Authorization", adminOtro.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String pathDe(String categoryId) {
        return jdbc.queryForObject("select path from category where id = ?", String.class, UUID.fromString(categoryId));
    }

    private String crearCatalogo(TestAuth.Actor actor, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/catalogs")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"defaultCurrency\":\"COP\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearCategoria(TestAuth.Actor actor, String catalogId, String name, String parentId)
            throws Exception {
        String body = parentId == null
                ? "{\"name\":\"" + name + "\"}"
                : "{\"name\":\"" + name + "\",\"parentId\":\"" + parentId + "\"}";
        MvcResult result = mockMvc.perform(post("/api/v1/catalogs/{id}/categories", catalogId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }
}

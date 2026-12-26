package com.nexsys.marketplace.pricing.api;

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

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-15 sobre H2: calculo determinista con desglose de 7 pasos, replay con el mismo {@code inputsHash},
 * {@code GET /{id}} y {@code /explain}, {@code 422 PRICE_NOT_FOUND}, {@code 404} de SKU no publicado o
 * partner ajeno, {@code 422 SUBSCRIPTION_TERM_REQUIRED}, precedencia tier > publica (y lista vencida
 * ignorada), outbox/auditoria y RBAC. La RLS, la inmutabilidad por trigger y la lista de contrato van en
 * {@code PricingPostgresTest}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class PricingApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void calcula_con_replay_estable_y_explica_cada_paso() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String partnerId = crearPartner(admin, "GOLD");
        String catalogId = crearCatalogo(admin);
        String categoryId = crearCategoria(admin, catalogId, "Portátiles");
        String productId = crearProducto(admin, catalogId, manufacturerId, categoryId, "Portátil Nexsys 14",
                "HARDWARE");
        String skuId = crearSku(admin, productId, "nex-lap14-16", "Laptop 16GB 512GB", null, null);
        mockMvc.perform(post("/api/v1/products/{id}/publish", productId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        insertarLista(tenant, manufacturerId, "Lista pública", "COP", LocalDate.of(2020, 1, 1), null,
                "ACTIVE", true, null);
        insertarItem(tenant, "Lista pública", skuId, "1000.0000", 1, null, "PER_UNIT", 0);

        String cuerpo = "{\"partnerId\":\"" + partnerId + "\",\"skuId\":\"" + skuId + "\",\"quantity\":3}";
        MvcResult primera = mockMvc.perform(post("/api/v1/pricing/calculations")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.basePrice").value("3000.0000"))
                .andExpect(jsonPath("$.discountTotal").value("0.0000"))
                .andExpect(jsonPath("$.finalPrice").value("3000.00"))
                .andExpect(jsonPath("$.priceListVersion").value(1))
                .andExpect(jsonPath("$.validUntil").isNotEmpty())
                .andExpect(jsonPath("$.breakdown.length()").value(7))
                .andExpect(jsonPath("$.breakdown[0].code").value("PRICE_LIST"))
                .andExpect(jsonPath("$.breakdown[0].result").value("Lista pública"))
                .andExpect(jsonPath("$.breakdown[1].code").value("BASE_PRICE"))
                .andExpect(jsonPath("$.breakdown[1].base").value("1000.0000"))
                .andExpect(jsonPath("$.breakdown[1].result").value("3000.0000"))
                .andExpect(jsonPath("$.breakdown[2].code").value("RULES"))
                .andExpect(jsonPath("$.breakdown[3].code").value("DISCOUNT_CAP"))
                .andExpect(jsonPath("$.breakdown[4].code").value("FLOOR"))
                .andExpect(jsonPath("$.breakdown[5].code").value("ROUNDING"))
                .andExpect(jsonPath("$.breakdown[5].result").value("3000.00"))
                .andExpect(jsonPath("$.breakdown[6].code").value("PERSISTENCE"))
                .andReturn();
        JsonNode calculo = read(primera);
        String id = calculo.path("id").asText();
        String hash = calculo.path("inputsHash").asText();
        assertThat(hash).hasSize(64);
        assertThat(calculo.path("breakdown").get(6).path("detail").asText()).contains(hash);

        // Replay: mismos insumos y misma fecha -> mismo inputsHash y mismo finalPrice, otro calculo.
        MvcResult repeticion = mockMvc.perform(post("/api/v1/pricing/calculations")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode segundo = read(repeticion);
        assertThat(segundo.path("id").asText()).isNotEqualTo(id);
        assertThat(segundo.path("inputsHash").asText()).isEqualTo(hash);
        assertThat(segundo.path("finalPrice").asText()).isEqualTo("3000.00");

        // Cambiar la cantidad cambia el hash y el precio.
        mockMvc.perform(post("/api/v1/pricing/calculations")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partnerId + "\",\"skuId\":\"" + skuId + "\",\"quantity\":4}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.finalPrice").value("4000.00"))
                .andExpect(jsonPath("$.inputsHash").value(org.hamcrest.Matchers.not(hash)));

        // Consulta y explicacion: el desglose persistido, sin recalcular.
        mockMvc.perform(get("/api/v1/pricing/calculations/{id}", id).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inputsHash").value(hash))
                .andExpect(jsonPath("$.breakdown.length()").value(7));
        mockMvc.perform(get("/api/v1/pricing/calculations/{id}/explain", id).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calculationId").value(id))
                .andExpect(jsonPath("$.priceListVersion").value(1))
                .andExpect(jsonPath("$.breakdown.length()").value(7))
                .andExpect(jsonPath("$.note").isNotEmpty());

        assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'PriceCalculated'",
                Integer.class, tenant)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_event where tenant_id = ? and action = 'PriceCalculated'",
                Integer.class, tenant)).isEqualTo(3);
    }

    @Test
    void errores_de_dominio_precedencia_y_acceso() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        String manufacturerId = crearFabricante(admin);
        String partnerId = crearPartner(admin, "GOLD");
        String catalogId = crearCatalogo(admin);
        String categoryId = crearCategoria(admin, catalogId, "Portátiles");
        String productId = crearProducto(admin, catalogId, manufacturerId, categoryId, "Portátil Nexsys 14",
                "HARDWARE");
        String skuId = crearSku(admin, productId, "nex-lap14-16", "Laptop 16GB 512GB", null, null);
        mockMvc.perform(post("/api/v1/products/{id}/publish", productId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        String cuerpo = "{\"partnerId\":\"" + partnerId + "\",\"skuId\":\"" + skuId + "\",\"quantity\":3}";

        // Sin lista ni item: 422 PRICE_NOT_FOUND.
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PRICE_NOT_FOUND"));

        // Lista publica (1000.0000), lista por tier GOLD (900.0000) y lista publica vencida (500.0000).
        insertarLista(tenant, manufacturerId, "Lista pública", "COP", LocalDate.of(2020, 1, 1), null,
                "ACTIVE", true, null);
        insertarItem(tenant, "Lista pública", skuId, "1000.0000", 1, null, "PER_UNIT", 0);
        insertarLista(tenant, manufacturerId, "Lista tier GOLD", "COP", LocalDate.of(2020, 1, 1), null,
                "ACTIVE", false, "GOLD");
        insertarItem(tenant, "Lista tier GOLD", skuId, "900.0000", 1, null, "PER_UNIT", 0);
        insertarLista(tenant, manufacturerId, "Lista vencida", "COP", LocalDate.of(2019, 1, 1),
                LocalDate.of(2020, 12, 31), "ACTIVE", true, null);
        insertarItem(tenant, "Lista vencida", skuId, "500.0000", 1, null, "PER_UNIT", 0);

        // Gana la lista por tier (900 x 3 = 2700.00); la vencida no se usa.
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.finalPrice").value("2700.00"))
                .andExpect(jsonPath("$.breakdown[0].result").value("Lista tier GOLD"));

        // Partner ajeno al tenant: 404. Cantidad cero: 400.
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + UUID.randomUUID() + "\",\"skuId\":\"" + skuId
                                + "\",\"quantity\":3}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partnerId + "\",\"skuId\":\"" + skuId + "\",\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // SKU de producto DRAFT: 404.
        String borrador = crearProducto(admin, catalogId, manufacturerId, categoryId, "Portátil borrador",
                "HARDWARE");
        String skuBorrador = crearSku(admin, borrador, "nex-lap-draft", "Laptop borrador", null, null);
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partnerId + "\",\"skuId\":\"" + skuBorrador
                                + "\",\"quantity\":1}"))
                .andExpect(status().isNotFound());

        // Suscripcion sin termino: 422 SUBSCRIPTION_TERM_REQUIRED; con termino: 201.
        String cloud = crearProducto(admin, catalogId, manufacturerId, categoryId, "Nexsys Cloud", "CLOUD");
        String skuCloud = crearSku(admin, cloud, "nex-cloud-seat", "Nexsys Cloud por asiento", "SUBSCRIPTION", 12);
        mockMvc.perform(post("/api/v1/products/{id}/publish", cloud).header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        insertarItem(tenant, "Lista pública", skuCloud, "10.0000", 1, null, "PER_UNIT", 0);
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partnerId + "\",\"skuId\":\"" + skuCloud
                                + "\",\"quantity\":10}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_TERM_REQUIRED"));
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"" + partnerId + "\",\"skuId\":\"" + skuCloud
                                + "\",\"quantity\":10,\"termMonths\":12}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.finalPrice").value("100.00"));

        // RBAC: VIEWER no calcula (403 FORBIDDEN), SALES y RESELLER si; sin token 401; otro tenant 404.
        String idCalculo = read(mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization",
                        admin.bearer()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated()).andReturn()).path("id").asText();
        TestAuth.Actor viewer = testAuth.actorFor(tenant, "VIEWER");
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/v1/pricing/calculations/{id}", idCalculo).header("Authorization", viewer.bearer()))
                .andExpect(status().isOk());
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated());
        TestAuth.Actor reseller = testAuth.actorFor(tenant, "RESELLER");
        mockMvc.perform(post("/api/v1/pricing/calculations").header("Authorization", reseller.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/pricing/calculations").contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isUnauthorized());
        TestAuth.Actor otroAdmin = testAuth.actorFor(UUID.randomUUID(), "ADMIN");
        mockMvc.perform(get("/api/v1/pricing/calculations/{id}", idCalculo).header("Authorization",
                        otroAdmin.bearer()))
                .andExpect(status().isNotFound());
    }

    private JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String sufijo() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private void insertarLista(UUID tenant, String manufacturerId, String name, String currency, LocalDate from,
                               LocalDate to, String status, boolean isPublic, String tier) {
        jdbc.update("""
                        insert into price_list (id, tenant_id, manufacturer_id, name, currency, valid_from, valid_to,
                                                status, version, revision, is_public, partner_tier)
                        values (?, ?, ?, ?, ?, ?, ?, ?, 0, 1, ?, ?)
                        """, UUID.randomUUID(), tenant, UUID.fromString(manufacturerId), name, currency,
                Date.valueOf(from), to == null ? null : Date.valueOf(to), status, isPublic, tier);
    }

    private void insertarItem(UUID tenant, String listName, String skuId, String price, int minimumQuantity,
                              Integer termMonths, String basis, int priority) {
        UUID listId = jdbc.queryForObject(
                "select id from price_list where tenant_id = ? and name = ?", UUID.class, tenant, listName);
        jdbc.update("""
                        insert into price_list_item (id, tenant_id, price_list_id, sku_id, list_price,
                                                     minimum_quantity, term_months, price_basis, priority)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, UUID.randomUUID(), tenant, listId, UUID.fromString(skuId), new BigDecimal(price),
                minimumQuantity, termMonths, basis, priority);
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

    private String crearPartner(TestAuth.Actor actor, String tier) throws Exception {
        String code = "P-" + sufijo();
        MvcResult result = mockMvc.perform(post("/api/v1/partners")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","legalName":"Partner %s","type":"RESELLER","tier":"%s",
                                 "creditLimit":5000000,"creditCurrency":"COP","territory":"CO","segment":"ENTERPRISE",
                                 "paymentTerms":30}
                                """.formatted(code, code, tier)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearCatalogo(TestAuth.Actor actor) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/catalogs")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Catálogo de precios\",\"defaultCurrency\":\"COP\"}"))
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

    private String crearProducto(TestAuth.Actor actor, String catalogId, String manufacturerId, String categoryId,
                                 String name, String type) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"catalogId":"%s","manufacturerId":"%s","categoryId":"%s","type":"%s","name":"%s"}
                                """.formatted(catalogId, manufacturerId, categoryId, type, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }

    private String crearSku(TestAuth.Actor actor, String productId, String skuCode, String name,
                            String licenseType, Integer termMonths) throws Exception {
        String extra = "";
        if (licenseType != null) {
            extra = ",\"licenseType\":\"" + licenseType + "\"";
        }
        if (termMonths != null) {
            extra += ",\"termMonths\":" + termMonths;
        }
        MvcResult result = mockMvc.perform(post("/api/v1/products/{id}/skus", productId)
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuCode\":\"" + skuCode + "\",\"name\":\"" + name + "\"" + extra + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result).path("id").asText();
    }
}

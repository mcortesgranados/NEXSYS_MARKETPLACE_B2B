package com.nexsys.marketplace.catalog.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.catalog.app.CatalogQueryService;
import com.nexsys.marketplace.catalog.app.CatalogSearchResponse;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.DefineAttributeRequest;
import com.nexsys.marketplace.catalog.domain.AttributeType;
import com.nexsys.marketplace.network.app.AddContractRuleRequest;
import com.nexsys.marketplace.network.app.ContractService;
import com.nexsys.marketplace.network.app.GrantAuthorizationRequest;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.app.SignContractRequest;
import com.nexsys.marketplace.network.domain.AuthorizationType;
import com.nexsys.marketplace.network.domain.ContractRuleScope;
import com.nexsys.marketplace.network.domain.ContractRuleType;
import com.nexsys.marketplace.network.domain.ContractType;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-11, criterio de rendimiento: con <b>10.000 SKU</b> publicados y elegibles (2.500 productos x 4 SKU,
 * con dos atributos normalizados cada uno) la busqueda completa ({@code GET /api/v1/catalog/search}:
 * elegibilidad + recuento + pagina + atributos + facetas) debe tener <b>p95 &lt; 300 ms</b> sobre
 * PostgreSQL real con RLS. El cronometraje es local a la maquina de pruebas; la asercion falla si el p95
 * medido supera el umbral. Precondicion: tras la carga masiva se ejecuta {@code ANALYZE product, sku,
 * sku_attribute_value} (lo que hace autovacuum en produccion); sin estadisticas el planificador puede
 * elegir un plan patologico y la primera corrida local se quedo colgada hasta cancelarla (ver 06 y
 * {@code AI_CONTEXT.md} §3, limite declarado).
 */
@EnabledIfSystemProperty(named = "nexsys.perf", matches = "true",
        disabledReason = "Medicion de rendimiento opt-in (-Dnexsys.perf=true): depende de las estadisticas del planificador")
class CatalogSearchPerformancePostgresTest extends AbstractPostgresTest {

    private static final int PRODUCTS = 2500;
    private static final int SKUS_PER_PRODUCT = 4;
    private static final int WARMUP = 3;
    private static final int ITERATIONS = 20;
    private static final long P95_BUDGET_MS = 300;
    private static final LocalDate DESDE = LocalDate.of(2020, 1, 1);
    private static final LocalDate HASTA = LocalDate.of(2099, 12, 31);

    @Autowired
    private CatalogQueryService catalogQueryService;

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private ManufacturerService manufacturerService;

    @Autowired
    private PartnerService partnerService;

    @Autowired
    private ContractService contractService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void busqueda_con_diez_mil_sku_cumple_p95_menor_a_300_ms() throws Exception {
        UUID tenant = crearTenant("PRF");
        UUID actor = UUID.randomUUID();
        UUID partner;
        UUID catalogId;
        UUID categoryId;
        UUID attrRam;
        UUID attrStorage;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            partner = partnerService.register(new RegisterPartnerRequest("PRF-" + sufijo(), "Partner Rendimiento",
                    PartnerType.RESELLER, "GOLD", new BigDecimal("900000000"), "COP", null, "CO", "ENTERPRISE", 30),
                    actor).id();
            UUID manufacturerId = manufacturerService.register(new RegisterManufacturerRequest("MFR-" + sufijo(),
                    "Fabricante Rendimiento", "Marca", "CO", "https://example.test", null), actor).id();
            manufacturerService.grant(manufacturerId, new GrantAuthorizationRequest(partner, AuthorizationType.RESELLER,
                    "CO", "ENTERPRISE", DESDE, HASTA), actor);
            UUID contractId = contractService.sign(new SignContractRequest(partner, manufacturerId, "CTR-" + sufijo(),
                    ContractType.FRAMEWORK, "COP", DESDE, HASTA, 30, new BigDecimal("900000000"), false), actor).id();
            contractService.addRule(contractId, new AddContractRuleRequest(ContractRuleType.DISCOUNT,
                    ContractRuleScope.MANUFACTURER, null, json.readTree("{\"percent\":5}"), 100, true), actor);
            contractService.activate(contractId, actor);
            catalogId = catalogService.createCatalog(new CreateCatalogRequest("Catálogo Rendimiento", "COP", null),
                    actor).id();
            categoryId = catalogService.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor)
                    .id();
            attrRam = catalogService.defineAttribute(new DefineAttributeRequest(catalogId, "ram_gb", "Memoria RAM",
                    AttributeType.NUMBER, "GB", true), actor).id();
            attrStorage = catalogService.defineAttribute(new DefineAttributeRequest(catalogId, "storage_gb",
                    "Almacenamiento", AttributeType.NUMBER, "GB", true), actor).id();

            insertarCatalogo(tenant, manufacturerId, catalogId, categoryId, attrRam, attrStorage);
        }

        CatalogSearchResponse primera = buscar(tenant, partner);
        assertThat(primera.totalElements()).isGreaterThan(0);
        assertThat(primera.eligibleCount()).isEqualTo(PRODUCTS * SKUS_PER_PRODUCT);
        assertThat(primera.items()).hasSize(20);

        for (int i = 0; i < WARMUP; i++) {
            buscar(tenant, partner);
        }
        long[] elapsedNanos = new long[ITERATIONS];
        for (int i = 0; i < ITERATIONS; i++) {
            long start = System.nanoTime();
            CatalogSearchResponse response = buscar(tenant, partner);
            elapsedNanos[i] = System.nanoTime() - start;
            assertThat(response.totalElements()).isGreaterThan(0);
        }
        Arrays.sort(elapsedNanos);
        double p95Ms = elapsedNanos[(int) Math.ceil(ITERATIONS * 0.95) - 1] / 1_000_000.0;
        double medianMs = elapsedNanos[ITERATIONS / 2] / 1_000_000.0;
        System.out.printf("[WF-11] busqueda con %d SKU: mediana %.1f ms, p95 %.1f ms (%d iteraciones)%n",
                PRODUCTS * SKUS_PER_PRODUCT, medianMs, p95Ms, ITERATIONS);
        assertThat(p95Ms).as("p95 de la busqueda con 10.000 SKU en ms").isLessThan(P95_BUDGET_MS);

        // Limpieza: las filas grandes del tenant de rendimiento no deben acumularse entre corridas.
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            jdbc.update("delete from sku_attribute_value where tenant_id = ?", tenant);
            jdbc.update("delete from sku where tenant_id = ?", tenant);
            jdbc.update("delete from product where tenant_id = ?", tenant);
        });
    }

    private CatalogSearchResponse buscar(UUID tenant, UUID partner) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            return catalogQueryService.search("portatil 16 512", "ram_gb=16", null, null, partner, 0, 20);
        }
    }

    /** Inserta 2.500 productos PUBLICADOS con 4 SKU ACTIVE cada uno y dos valores normalizados por SKU. */
    private void insertarCatalogo(UUID tenant, UUID manufacturerId, UUID catalogId, UUID categoryId, UUID attrRam,
                                  UUID attrStorage) {
        Instant now = Instant.now();
        Timestamp ts = Timestamp.from(now);
        List<UUID> productIds = new ArrayList<>(PRODUCTS);
        List<UUID> skuIds = new ArrayList<>(PRODUCTS * SKUS_PER_PRODUCT);
        List<String> skuText = new ArrayList<>(PRODUCTS * SKUS_PER_PRODUCT);
        List<Integer> rams = new ArrayList<>(PRODUCTS * SKUS_PER_PRODUCT);
        List<Integer> storages = new ArrayList<>(PRODUCTS * SKUS_PER_PRODUCT);
        for (int p = 0; p < PRODUCTS; p++) {
            productIds.add(UUID.randomUUID());
            for (int s = 0; s < SKUS_PER_PRODUCT; s++) {
                int ram = (p + s) % 4 == 0 ? 16 : ((p + s) % 4 == 1 ? 32 : 64);
                int storage = (p + s) % 2 == 0 ? 512 : 1024;
                skuIds.add(UUID.randomUUID());
                skuText.add("Laptop " + ram + "GB " + storage + "GB");
                rams.add(ram);
                storages.add(storage);
            }
        }
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());

            jdbc.batchUpdate("""
                    insert into product (id, tenant_id, manufacturer_id, category_id, type, status, name, description,
                                         created_at, version, catalog_id, published_at, updated_at, search_text)
                    values (?, ?, ?, ?, 'HARDWARE', 'PUBLISHED', ?, null, ?, 0, ?, ?, ?, ?)
                    """, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    ps.setObject(1, productIds.get(i));
                    ps.setObject(2, tenant);
                    ps.setObject(3, manufacturerId);
                    ps.setObject(4, categoryId);
                    ps.setString(5, "Portátil Nexsys " + i);
                    ps.setTimestamp(6, ts);
                    ps.setObject(7, catalogId);
                    ps.setTimestamp(8, ts);
                    ps.setTimestamp(9, ts);
                    ps.setString(10, ("portatil nexsys " + i + " laptop " + rams.get(i * SKUS_PER_PRODUCT) + "gb "
                            + storages.get(i * SKUS_PER_PRODUCT) + "gb ram gb " + rams.get(i * SKUS_PER_PRODUCT)
                            + " storage gb " + storages.get(i * SKUS_PER_PRODUCT)));
                }

                @Override
                public int getBatchSize() {
                    return PRODUCTS;
                }
            });

            jdbc.batchUpdate("""
                    insert into sku (id, product_id, sku_code, name, status, term_months, created_at, version,
                                     tenant_id, uom, tax_category, license_type, attributes)
                    values (?, ?, ?, ?, 'ACTIVE', null, ?, 0, ?, 'UNIT', 'STANDARD', null, null)
                    """, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    int productIndex = i / SKUS_PER_PRODUCT;
                    ps.setObject(1, skuIds.get(i));
                    ps.setObject(2, productIds.get(productIndex));
                    ps.setString(3, "PRF-" + productIndex + "-" + (i % SKUS_PER_PRODUCT));
                    ps.setString(4, skuText.get(i));
                    ps.setTimestamp(5, ts);
                    ps.setObject(6, tenant);
                }

                @Override
                public int getBatchSize() {
                    return skuIds.size();
                }
            });

            jdbc.batchUpdate("""
                    insert into sku_attribute_value (id, tenant_id, sku_id, attribute_id, raw_value, normalized_value)
                    values (?, ?, ?, ?, ?, ?)
                    """, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    boolean ram = i % 2 == 0;
                    int skuIndex = i / 2;
                    ps.setObject(1, UUID.randomUUID());
                    ps.setObject(2, tenant);
                    ps.setObject(3, skuIds.get(skuIndex));
                    ps.setObject(4, ram ? attrRam : attrStorage);
                    String value = String.valueOf(ram ? rams.get(skuIndex) : storages.get(skuIndex));
                    ps.setString(5, value);
                    ps.setString(6, value);
                }

                @Override
                public int getBatchSize() {
                    return skuIds.size() * 2;
                }
            });
        });
        // Autovacuum analiza las tablas tras la carga masiva; se replica aqui para medir con estadisticas
        // (sin ellas el planificador puede elegir un plan patologico: observado en la primera corrida local).
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            jdbc.execute("analyze product");
            jdbc.execute("analyze sku");
            jdbc.execute("analyze sku_attribute_value");
        });
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private static String sufijo() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}

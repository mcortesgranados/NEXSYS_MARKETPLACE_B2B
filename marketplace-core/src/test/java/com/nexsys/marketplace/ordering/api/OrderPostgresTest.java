package com.nexsys.marketplace.ordering.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.ordering.app.OrderResponse;
import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderRepository;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyPurgeJob;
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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-26 y WF-29 sobre PostgreSQL real: V14 aplicada por Flyway, RLS activa con el rol
 * {@code marketplace_app}, historial persistido, idempotencia real (misma transaccion que el efecto),
 * concurrencia de dos POST con la misma clave y de dos confirmaciones, TTL, purga y bloqueo optimista.
 * H2 no sirve para nada de esto (sin RLS, sin bloqueo real de la PK).
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class OrderPostgresTest extends AbstractPostgresTest {

    private static final UUID SKU = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID ACTOR = UUID.fromString("44444444-4444-4444-4444-444444444444");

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
    private SalesOrderRepository orders;

    @Autowired
    private IdempotencyPurgeJob purgeJob;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void el_flujo_persiste_orden_historial_y_outbox_y_rls_aisla_por_tenant() throws Exception {
        Escenario a = crearEscenario("ORD");
        Escenario b = crearEscenario("ORD");
        String key = clave();

        String orderId = json.readTree(crearOrden(a, key, body(a.partnerId(), 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();
        confirmar(a, orderId).andExpect(status().isOk());

        assertThat(contarEnTenant(a.tenantId(),
                "select count(*) from sales_order where id = ? and status = 'CONFIRMED' and credit_status = 'APPROVED' and idempotency_key = ?",
                UUID.fromString(orderId), key)).isEqualTo(1);
        assertThat(consultarEnTenant(a.tenantId(), String.class,
                "select status from sales_order_line where order_id = ?", UUID.fromString(orderId))).isEqualTo("HELD");
        assertThat(contarEnTenant(a.tenantId(),
                "select count(*) from sales_order_line where order_id = ? and reservation_id is not null",
                UUID.fromString(orderId))).isEqualTo(1);

        // Fuera del ambito del tenant la RLS no devuelve filas; dentro, el historial esta completo y ordenado.
        assertThat(jdbc.queryForList("select to_status from order_status_history where order_id = ?",
                String.class, UUID.fromString(orderId))).isEmpty();
        List<String> historial = enTenant(a.tenantId(), () -> jdbc.queryForList(
                "select to_status from order_status_history where order_id = ? order by occurred_at",
                String.class, UUID.fromString(orderId)));
        assertThat(historial).containsExactly("DRAFT", "PENDING_VALIDATION", "CONFIRMED");
        assertThat(contarEnTenant(a.tenantId(),
                "select count(*) from order_status_history where order_id = ? and actor_id = ?",
                UUID.fromString(orderId), a.actor().userId())).isEqualTo(3);
        assertThat(contarEnTenant(a.tenantId(),
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderDraftCreated' and tenant_id = ?",
                UUID.fromString(orderId), a.tenantId())).isEqualTo(1);
        assertThat(contarEnTenant(a.tenantId(),
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderPlaced' and tenant_id = ?",
                UUID.fromString(orderId), a.tenantId())).isEqualTo(1);
        assertThat(contarEnTenant(a.tenantId(),
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderConfirmed' and status = 'PENDING'",
                UUID.fromString(orderId))).isEqualTo(1);

        // Tenant B no ve la orden de A: la RLS la oculta y la API responde 404.
        mockMvc.perform(get("/api/v1/orders/{id}", orderId).header("Authorization", b.actor().bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", orderId).header("Authorization", b.actor().bearer()))
                .andExpect(status().isNotFound());
        // El listado tambien queda acotado por RLS: B no ve la orden de A, A si se ve a si mismo.
        mockMvc.perform(get("/api/v1/orders").header("Authorization", b.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/orders").header("Authorization", a.actor().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(orderId))
                .andExpect(jsonPath("$.items[0].status").value("CONFIRMED"));
    }

    @Test
    void dos_post_concurrentes_con_la_misma_clave_crean_una_sola_orden_y_responden_igual() throws Exception {
        Escenario escenario = crearEscenario("IDEM");
        String key = clave();
        String requestBody = body(escenario.partnerId(), 2);

        List<MvcResult> results = enParalelo(
                () -> crearOrden(escenario, key, requestBody).andReturn(),
                () -> crearOrden(escenario, key, requestBody).andReturn());

        assertThat(results).allSatisfy(result -> assertThat(result.getResponse().getStatus()).isEqualTo(201));
        JsonNode first = json.readTree(results.get(0).getResponse().getContentAsString());
        JsonNode second = json.readTree(results.get(1).getResponse().getContentAsString());
        assertThat(second).isEqualTo(first);
        long replays = results.stream()
                .filter(result -> "true".equals(result.getResponse().getHeader(IdempotencyService.REPLAYED_HEADER)))
                .count();
        assertThat(replays).as("una respuesta original y una reproducida").isEqualTo(1);

        UUID orderId = UUID.fromString(first.path("id").asText());
        assertThat(contarEnTenant(escenario.tenantId(), "select count(*) from sales_order where tenant_id = ?",
                escenario.tenantId())).isEqualTo(1);
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from outbox_event where tenant_id = ? and event_type = 'OrderDraftCreated'",
                escenario.tenantId())).isEqualTo(1);

        // El registro de idempotencia quedo COMPLETED con la respuesta jsonb guardada.
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "select status from idempotency_record where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key)).isEqualTo("COMPLETED");
        assertThat(consultarEnTenant(escenario.tenantId(), Integer.class,
                "select response_status from idempotency_record where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key)).isEqualTo(201);
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "select response_body->>'id' from idempotency_record where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key)).isEqualTo(orderId.toString());
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "select operation from idempotency_record where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key)).isEqualTo("POST /api/v1/orders");
        assertThat(consultarEnTenant(escenario.tenantId(), Integer.class,
                "select count(*) from idempotency_record where tenant_id = ? and \"key\" = ? and char_length(request_hash) = 64 and expires_at > created_at + interval '23 hours'",
                escenario.tenantId(), key)).isEqualTo(1);
    }

    @Test
    void la_misma_clave_con_otro_cuerpo_es_422_y_la_clave_no_colisiona_entre_tenants() throws Exception {
        Escenario a = crearEscenario("REU");
        Escenario b = crearEscenario("REU");
        String key = clave();
        String orderA = json.readTree(crearOrden(a, key, body(a.partnerId(), 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();

        crearOrden(a, key, body(a.partnerId(), 3))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
                .andExpect(jsonPath("$.status").value(422));
        assertThat(contarEnTenant(a.tenantId(), "select count(*) from sales_order where tenant_id = ?", a.tenantId()))
                .isEqualTo(1);

        // La clave pertenece al tenant: B puede usar la misma clave sin colisionar con A.
        String orderB = json.readTree(crearOrden(b, key, body(b.partnerId(), 3))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER))
                .andReturn().getResponse().getContentAsString()).path("id").asText();
        assertThat(orderB).isNotEqualTo(orderA);
        assertThat(contarEnTenant(b.tenantId(), "select count(*) from sales_order where tenant_id = ?", b.tenantId()))
                .isEqualTo(1);
    }

    @Test
    void una_clave_caducada_se_trata_como_nueva() throws Exception {
        Escenario escenario = crearEscenario("TTL");
        String key = clave();
        String firstOrder = json.readTree(crearOrden(escenario, key, body(escenario.partnerId(), 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();

        ejecutarEnTenant(escenario.tenantId(), () -> jdbc.update(
                "update idempotency_record set expires_at = now() - interval '1 minute' where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key));

        String secondOrder = json.readTree(crearOrden(escenario, key, body(escenario.partnerId(), 3))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER))
                .andReturn().getResponse().getContentAsString()).path("id").asText();

        assertThat(secondOrder).isNotEqualTo(firstOrder);
        assertThat(contarEnTenant(escenario.tenantId(), "select count(*) from sales_order where tenant_id = ?",
                escenario.tenantId())).isEqualTo(2);
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "select response_body->>'id' from idempotency_record where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key)).isEqualTo(secondOrder);
    }

    @Test
    void un_error_del_caso_de_uso_no_deja_registro_y_la_clave_sigue_libre() throws Exception {
        Escenario escenario = crearEscenario("ERR");
        String key = clave();

        crearOrden(escenario, key, "{\"partnerId\":\"" + escenario.partnerId() + "\",\"currency\":\"COP\",\"lines\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from idempotency_record where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key)).isZero();

        crearOrden(escenario, key, body(escenario.partnerId(), 2))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyService.REPLAYED_HEADER));
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "select status from idempotency_record where tenant_id = ? and \"key\" = ?",
                escenario.tenantId(), key)).isEqualTo("COMPLETED");
    }

    @Test
    void la_purga_borra_caducados_de_varios_tenants() throws Exception {
        Escenario a = crearEscenario("PUR");
        Escenario b = crearEscenario("PUR");
        String keyA = clave();
        String keyB = clave();
        crearOrden(a, keyA, body(a.partnerId(), 2)).andExpect(status().isCreated());
        crearOrden(b, keyB, body(b.partnerId(), 2)).andExpect(status().isCreated());
        ejecutarEnTenant(a.tenantId(), () -> jdbc.update(
                "update idempotency_record set expires_at = now() - interval '1 minute' where tenant_id = ? and \"key\" = ?",
                a.tenantId(), keyA));
        ejecutarEnTenant(b.tenantId(), () -> jdbc.update(
                "update idempotency_record set expires_at = now() - interval '1 minute' where tenant_id = ? and \"key\" = ?",
                b.tenantId(), keyB));

        int purged = purgeJob.purgeExpired();

        assertThat(purged).isGreaterThanOrEqualTo(2);
        assertThat(contarEnTenant(a.tenantId(), "select count(*) from idempotency_record where tenant_id = ? and \"key\" = ?",
                a.tenantId(), keyA)).isZero();
        assertThat(contarEnTenant(b.tenantId(), "select count(*) from idempotency_record where tenant_id = ? and \"key\" = ?",
                b.tenantId(), keyB)).isZero();
    }

    @Test
    void dos_confirmaciones_concurrentes_dejan_una_sola_confirmada_y_la_otra_es_409() throws Exception {
        Escenario escenario = crearEscenario("CONF");
        String orderId = json.readTree(crearOrden(escenario, clave(), body(escenario.partnerId(), 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();

        List<MvcResult> results = enParalelo(
                () -> confirmar(escenario, orderId).andReturn(),
                () -> confirmar(escenario, orderId).andReturn());

        List<Integer> statuses = results.stream().map(result -> result.getResponse().getStatus()).sorted().toList();
        assertThat(statuses).containsExactly(200, 409);
        MvcResult rejected = results.stream().filter(result -> result.getResponse().getStatus() == 409).findFirst().orElseThrow();
        assertThat(rejected.getResponse().getContentAsString()).containsAnyOf("ILLEGAL_STATE_TRANSITION", "CONCURRENT_MODIFICATION");

        UUID id = UUID.fromString(orderId);
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "select status from sales_order where id = ?", id)).isEqualTo("CONFIRMED");
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from order_status_history where order_id = ? and to_status = 'CONFIRMED'", id)).isEqualTo(1);
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderConfirmed'", id)).isEqualTo(1);
    }

    @Test
    void el_bloqueo_optimista_rechaza_una_escritura_con_version_obsoleta() throws Exception {
        Escenario escenario = crearEscenario("OPT");
        String orderId = json.readTree(crearOrden(escenario, clave(), body(escenario.partnerId(), 2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();
        UUID id = UUID.fromString(orderId);

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            SalesOrder copyA = transactions.execute(status -> cargar(id));
            SalesOrder copyB = transactions.execute(status -> cargar(id));

            transactions.executeWithoutResult(status -> {
                copyA.submit(ACTOR, "A");
                orders.save(copyA);
            });

            assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
                copyB.submit(ACTOR, "B");
                orders.save(copyB);
            })).isInstanceOf(OptimisticLockingFailureException.class);
        }

        assertThat(consultarEnTenant(escenario.tenantId(), String.class, "select status from sales_order where id = ?", id))
                .isEqualTo("PENDING_VALIDATION");
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from order_status_history where order_id = ? and to_status = 'PENDING_VALIDATION'", id))
                .isEqualTo(1);
    }

    @Test
    void una_sola_orden_por_version_de_cotizacion_la_garantiza_el_indice_unico() throws Exception {
        Escenario escenario = crearEscenario("QUO");
        UUID quoteVersionId = UUID.randomUUID();
        String bodyWithQuote = """
                {"partnerId":"%s","quoteVersionId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":2,"unitPrice":4250000,"discountAmount":510000,"taxAmount":0,"termMonths":12}]}
                """.formatted(escenario.partnerId(), quoteVersionId, SKU);

        crearOrden(escenario, clave(), bodyWithQuote).andExpect(status().isCreated());
        crearOrden(escenario, clave(), bodyWithQuote)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(contarEnTenant(escenario.tenantId(),
                "select count(*) from sales_order where tenant_id = ? and quote_version_id = ?",
                escenario.tenantId(), quoteVersionId)).isEqualTo(1);
    }

    private record Escenario(UUID tenantId, UUID partnerId, TestAuth.Actor actor) {
    }

    /** Carga la orden y fuerza la inicializacion de sus colecciones para poder usarla ya desconectada. */
    private SalesOrder cargar(UUID id) {
        SalesOrder order = orders.findById(id).orElseThrow();
        order.getLines().size();
        order.getHistory().size();
        return order;
    }

    private Escenario crearEscenario(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        String tenantCode = code.toUpperCase();
        UUID tenantId = tenantService.create(new CreateTenantRequest(
                tenantCode, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
        UUID partnerId = UUID.randomUUID();
        ejecutarEnTenant(tenantId, () -> jdbc.update("""
                INSERT INTO partner (id, tenant_id, code, legal_name, type, tier, status, credit_currency, created_at)
                VALUES (?, ?, ?, 'Partner de prueba', 'RESELLER', 'SILVER', 'ACTIVE', 'COP', now())
                """, partnerId, tenantId, "P-" + partnerId.toString().substring(0, 8)));
        // WF-27: confirmar reserva cupo real; linea de credito de sobra en COP para el partner de la prueba.
        ejecutarEnTenant(tenantId, () -> jdbc.update("""
                INSERT INTO credit_account (id, tenant_id, partner_id, currency, limit_amount, reserved_amount,
                                            consumed_amount, version, created_at, updated_at)
                VALUES (?, ?, ?, 'COP', 100000000, 0, 0, 0, now(), now())
                """, UUID.randomUUID(), tenantId, partnerId));
        // E6: confirmar exige ATP real; se siembra un nodo y stock de sobra para el SKU de la prueba.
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
        TestAuth.Actor actor = testAuth.actorFor(tenantId, "SALES");
        return new Escenario(tenantId, partnerId, actor);
    }

    private org.springframework.test.web.servlet.ResultActions crearOrden(Escenario escenario, String key, String body)
            throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/v1/orders")
                .header("Authorization", escenario.actor().bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (key != null) {
            builder.header(IdempotencyService.HEADER, key);
        }
        return mockMvc.perform(builder);
    }

    private org.springframework.test.web.servlet.ResultActions confirmar(Escenario escenario, String orderId) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{id}/confirm", orderId)
                .header("Authorization", escenario.actor().bearer()));
    }

    private static String clave() {
        return UUID.randomUUID().toString();
    }

    private static String body(UUID partnerId, int quantity) {
        return """
                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":%d,"unitPrice":4250000,"discountAmount":510000,"taxAmount":0,"termMonths":12}]}
                """.formatted(partnerId, SKU, quantity);
    }

    /** Ejecuta una consulta o un update dentro del ambito de tenant (app.tenant_id) y lo revierte al salir. */
    private <T> T enTenant(UUID tenantId, java.util.function.Supplier<T> action) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return action.get();
        });
    }

    private void ejecutarEnTenant(UUID tenantId, Runnable action) {
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            action.run();
        });
    }

    private int contarEnTenant(UUID tenantId, String sql, Object... args) {
        Integer count = enTenant(tenantId, () -> jdbc.queryForObject(sql, Integer.class, args));
        return count == null ? 0 : count;
    }

    private <T> T consultarEnTenant(UUID tenantId, Class<T> type, String sql, Object... args) {
        return enTenant(tenantId, () -> jdbc.queryForObject(sql, type, args));
    }

    private static List<MvcResult> enParalelo(Callable<MvcResult> first, Callable<MvcResult> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<MvcResult> one = pool.submit(() -> {
                ready.countDown();
                start.await();
                return first.call();
            });
            Future<MvcResult> two = pool.submit(() -> {
                ready.countDown();
                start.await();
                return second.call();
            });
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return List.of(one.get(30, TimeUnit.SECONDS), two.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }
}

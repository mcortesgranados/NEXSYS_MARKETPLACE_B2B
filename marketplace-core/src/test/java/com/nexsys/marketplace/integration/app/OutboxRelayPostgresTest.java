package com.nexsys.marketplace.integration.app;

import com.nexsys.marketplace.integration.domain.ClaimedOutboxEvent;
import com.nexsys.marketplace.integration.domain.OutboxRelayStore;
import com.nexsys.marketplace.ordering.app.ConfirmOrderRequest;
import com.nexsys.marketplace.ordering.app.CreateOrderRequest;
import com.nexsys.marketplace.ordering.app.OrderLineRequest;
import com.nexsys.marketplace.ordering.app.OrderService;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.DeliveryOutcome;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetter;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.outbox.domain.OutboxStatus;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.support.OrderConfirmedEffectConsumer;
import com.nexsys.marketplace.support.RecordingDeadLetterSink;
import com.nexsys.marketplace.support.RecordingEventPublisher;
import com.nexsys.marketplace.support.RecordingOutboxConfiguration;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-30 sobre PostgreSQL real (cierra los 8 criterios de aceptacion del paquete): outbox, relay,
 * sweeper, replay e inbox con RLS activa y el rol de aplicacion sin BYPASSRLS.
 *
 * <p>Sin daemon Docker en la estacion de trabajo, el broker se sustituye por
 * {@link RecordingEventPublisher} y la DLQ por {@link RecordingDeadLetterSink} (mismo contrato de
 * {@code EventPublisher} / {@code DeadLetterSink}); Kafka por Testcontainers queda para el pipeline con
 * Docker (06 §3.5). Lo que se verifica aqui es la garantia del sistema: atomicidad con la transaccion
 * del caso de uso, reclamo con {@code SKIP LOCKED} sin duplicados, orden por agregado, backoff,
 * {@code FAILED} bloqueante, replay con el mismo {@code eventId} y deduplicacion por inbox.</p>
 */
@Import(RecordingOutboxConfiguration.class)
@TestPropertySource(properties = {
        "nexsys.outbox.publisher=recording",
        "nexsys.inbox.dead-letter=recording"
})
class OutboxRelayPostgresTest extends AbstractPostgresTest {

    private static final UUID SKU = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID ACTOR = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Autowired
    private TenantService tenantService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OutboxWriter outboxWriter;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private OutboxSweeper sweeper;

    @Autowired
    private OutboxRelayStore relayStore;

    @Autowired
    private OutboxReplayService replayService;

    @Autowired
    private RecordingEventPublisher publisher;

    @Autowired
    private RecordingDeadLetterSink deadLetters;

    @Autowired
    private InboxRepository inboxRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @BeforeEach
    void drenar_backlog_y_limpiar_grabadores() {
        MDC.remove("correlationId");
        publisher.reset();
        Instant ahora = Instant.now().plusSeconds(3600);
        for (int ciclo = 0; ciclo < 200; ciclo++) {
            if (relay.relayOnce(ahora).claimed() == 0) {
                break;
            }
        }
        publisher.reset();
        deadLetters.reset();
    }

    @AfterEach
    void limpiar_mdc() {
        MDC.remove("correlationId");
    }

    @Test
    void el_rollback_de_confirmar_no_deja_orden_ni_evento_en_el_outbox() {
        Escenario escenario = crearEscenario();
        UUID orderId = crearOrden(escenario);
        assertThat(contarEnTenant(escenario.tenantId(), """
                SELECT count(*) FROM outbox_event
                WHERE aggregate_id = ? AND event_type = 'OrderDraftCreated' AND tenant_id = ?
                """, orderId, escenario.tenantId())).isEqualTo(1);

        assertThatThrownBy(() -> {
            try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
                transactions.executeWithoutResult(status -> {
                    orderService.confirm(orderId, ConfirmOrderRequest.DEFAULT, ACTOR);
                    throw new IllegalStateException("rollback forzado por la prueba");
                });
            }
        }).isInstanceOf(IllegalStateException.class);

        // La orden sigue en DRAFT, sin transiciones nuevas, y del outbox desaparecieron OrderPlaced y OrderConfirmed.
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "SELECT status FROM sales_order WHERE id = ?", orderId)).isEqualTo("DRAFT");
        assertThat(contarEnTenant(escenario.tenantId(),
                "SELECT count(*) FROM order_status_history WHERE order_id = ? AND to_status <> 'DRAFT'", orderId)).isZero();
        assertThat(contarEnTenant(escenario.tenantId(), """
                SELECT count(*) FROM outbox_event
                WHERE aggregate_id = ? AND event_type IN ('OrderPlaced', 'OrderConfirmed')
                """, orderId)).isZero();
        assertThat(contarEnTenant(escenario.tenantId(),
                "SELECT count(*) FROM outbox_event WHERE aggregate_id = ? AND aggregate_version > 1", orderId)).isZero();
    }

    @Test
    void el_relay_caido_tras_publicar_se_libera_por_el_sweeper_y_el_inbox_deja_un_solo_efecto() {
        Escenario escenario = crearEscenario();
        UUID aggregateId = UUID.randomUUID();
        UUID eventId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            eventId = outboxWriter.append(escenario.tenantId(), "SalesOrder", aggregateId, "OrderConfirmed", 1,
                    Map.of("orderId", aggregateId.toString()));
        }

        // El relay reclama y muere despues de publicar (no marca PUBLISHED): la fila queda PUBLISHING con lock de 30 s.
        Instant claimTime = Instant.now();
        List<ClaimedOutboxEvent> claimed = relayStore.claim(claimTime, 100);
        EventEnvelope envelope = claimed.stream()
                .filter(item -> item.envelope().eventId().equals(eventId))
                .findFirst()
                .orElseThrow()
                .envelope();
        assertThat(estadoEnTenant(escenario.tenantId(), eventId)).isEqualTo("PUBLISHING");

        // Mientras el lock vive, otro relay no la vuelve a reclamar.
        assertThat(relayStore.claim(claimTime.plusSeconds(20), 100))
                .noneMatch(item -> item.envelope().eventId().equals(eventId));

        // Vencido el lock hace mas de 2 minutos, el sweeper la devuelve a PENDING con un intento contado.
        OutboxSweeper.SweepRun sweep = sweeper.sweepOnce(claimTime.plusSeconds(180));
        assertThat(sweep.swept()).isGreaterThanOrEqualTo(1);
        assertThat(estadoEnTenant(escenario.tenantId(), eventId)).isEqualTo("PENDING");
        assertThat(consultarEnTenant(escenario.tenantId(), Integer.class,
                "SELECT retry_count FROM outbox_event WHERE id = ?", eventId)).isEqualTo(1);

        // El siguiente ciclo del relay la republica con el mismo eventId y la marca PUBLISHED.
        relay.relayOnce(claimTime.plusSeconds(240));
        assertThat(estadoEnTenant(escenario.tenantId(), eventId)).isEqualTo("PUBLISHED");
        assertThat(publisher.published().stream().filter(event -> event.eventId().equals(eventId)))
                .hasSize(1);
        assertThat(publisher.published().stream()
                .filter(event -> event.eventId().equals(eventId))
                .findFirst()
                .orElseThrow()
                .payload()).contains(aggregateId.toString());

        // Entrega doble (republicacion + reintento del transporte): dos entregas, un solo efecto.
        OrderConfirmedEffectConsumer consumer = consumidor();
        assertThat(consumer.receive(envelope)).isEqualTo(DeliveryOutcome.PROCESSED);
        assertThat(consumer.receive(envelope)).isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(contarEnTenant(escenario.tenantId(), """
                SELECT count(*) FROM audit_event WHERE resource_id = ? AND action = ?
                """, aggregateId, OrderConfirmedEffectConsumer.EFFECT_ACTION)).isEqualTo(1);
        assertThat(contarEnTenant(escenario.tenantId(), """
                SELECT count(*) FROM inbox_message WHERE consumer = ? AND message_id = ? AND status = 'PROCESSED'
                """, OrderConfirmedEffectConsumer.CONSUMER, eventId)).isEqualTo(1);
    }

    @Test
    void dos_relays_concurrentes_no_reclaman_la_misma_fila_ni_alteran_el_orden_por_agregado() throws Exception {
        Escenario escenario = crearEscenario();
        List<UUID> orderIds = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            UUID orderId = crearOrden(escenario);
            confirmar(escenario, orderId);
            orderIds.add(orderId);
        }
        publisher.reset();
        Instant now = Instant.now().plusSeconds(30);

        Callable<Void> ciclo = () -> {
            for (int i = 0; i < 6; i++) {
                relay.relayOnce(now);
            }
            return null;
        };
        enParalelo(ciclo, ciclo);

        List<EventEnvelope> ours = publisher.published().stream()
                .filter(event -> escenario.tenantId().equals(event.tenantId()))
                .toList();
        // 3 ordenes x (OrderDraftCreated, OrderPlaced, OrderConfirmed) + TenantProvisioned + 3 InventoryReserved (E6).
        assertThat(ours).hasSize(13);
        assertThat(ours).extracting(EventEnvelope::eventId).doesNotHaveDuplicates();

        for (UUID orderId : orderIds) {
            List<EventEnvelope> chain = ours.stream()
                    .filter(event -> orderId.equals(event.aggregateId()))
                    .toList();
            assertThat(chain).extracting(EventEnvelope::eventType)
                    .containsExactly("OrderDraftCreated", "OrderPlaced", "OrderConfirmed");
            assertThat(chain).extracting(EventEnvelope::aggregateVersion).containsExactly(1, 2, 3);
        }
        assertThat(contarEnTenant(escenario.tenantId(),
                "SELECT count(*) FROM outbox_event WHERE tenant_id = ? AND status = 'PUBLISHED' AND published_at IS NOT NULL",
                escenario.tenantId())).isEqualTo(13);
        assertThat(contarEnTenant(escenario.tenantId(),
                "SELECT count(*) FROM outbox_event WHERE tenant_id = ? AND status <> 'PUBLISHED'",
                escenario.tenantId())).isZero();
    }

    @Test
    void diez_fallos_dejan_el_evento_en_failed_bloquean_al_siguiente_y_el_replay_conserva_el_event_id() {
        Escenario escenario = crearEscenario();
        UUID orderId = crearOrden(escenario);
        UUID eventId = consultarEnTenant(escenario.tenantId(), UUID.class, """
                SELECT id FROM outbox_event WHERE aggregate_id = ? AND aggregate_version = 1
                """, orderId);
        publisher.failWith("broker caido");

        Instant base = Instant.now().plusSeconds(30);
        for (int intento = 1; intento <= 10; intento++) {
            relay.relayOnce(base.plusSeconds(intento * 3600L));
        }

        assertThat(estadoEnTenant(escenario.tenantId(), eventId)).isEqualTo("FAILED");
        assertThat(consultarEnTenant(escenario.tenantId(), Integer.class,
                "SELECT retry_count FROM outbox_event WHERE id = ?", eventId)).isEqualTo(10);
        assertThat(consultarEnTenant(escenario.tenantId(), String.class,
                "SELECT last_error FROM outbox_event WHERE id = ?", eventId)).contains("broker caido");

        // Un evento posterior del mismo agregado no se reclama mientras el anterior este en FAILED.
        UUID laterEventId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            laterEventId = outboxWriter.append(escenario.tenantId(), "SalesOrder", orderId, "OrderConfirmed", 1,
                    Map.of("orderId", orderId.toString()));
        }
        assertThat(consultarEnTenant(escenario.tenantId(), Integer.class,
                "SELECT aggregate_version FROM outbox_event WHERE id = ?", laterEventId)).isEqualTo(2);

        publisher.succeed();
        publisher.reset();
        OutboxRelay.RelayRun blocked = relay.relayOnce(base.plusSeconds(11 * 3600L));
        assertThat(publisher.published()).noneMatch(event -> orderId.equals(event.aggregateId()));
        assertThat(estadoEnTenant(escenario.tenantId(), laterEventId)).isEqualTo("PENDING");
        assertThat(consultarEnTenant(escenario.tenantId(), Integer.class,
                "SELECT retry_count FROM outbox_event WHERE id = ?", laterEventId)).isZero();

        // Replay manual: mismo eventId, de vuelta a PENDING y sin intentos.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            OutboxEventResponse replayed = replayService.replay(eventId);
            assertThat(replayed.id()).isEqualTo(eventId);
            assertThat(replayed.status()).isEqualTo(OutboxStatus.PENDING);
            assertThat(replayed.retryCount()).isZero();
            assertThat(replayed.lastError()).isNull();
        }

        // Tras el replay, el relay publica primero el evento reproducido y solo despues el siguiente del agregado.
        OutboxRelay.RelayRun first = relay.relayOnce(base.plusSeconds(12 * 3600L));
        OutboxRelay.RelayRun second = relay.relayOnce(base.plusSeconds(12 * 3600L));
        assertThat(first.claimed()).isEqualTo(1);
        assertThat(first.published()).isEqualTo(1);
        assertThat(second.claimed()).isEqualTo(1);
        assertThat(second.published()).isEqualTo(1);

        List<EventEnvelope> chain = publisher.published().stream()
                .filter(event -> orderId.equals(event.aggregateId()))
                .toList();
        assertThat(chain).extracting(EventEnvelope::eventId).containsExactly(eventId, laterEventId);
        assertThat(chain).extracting(EventEnvelope::aggregateVersion).containsExactly(1, 2);
        assertThat(estadoEnTenant(escenario.tenantId(), eventId)).isEqualTo("PUBLISHED");
        assertThat(estadoEnTenant(escenario.tenantId(), laterEventId)).isEqualTo("PUBLISHED");
    }

    @Test
    void una_version_futura_va_a_la_dlq_y_un_reintento_no_duplica_el_efecto() {
        Escenario escenario = crearEscenario();
        UUID aggregateId = UUID.randomUUID();
        OrderConfirmedEffectConsumer consumer = consumidor();

        EventEnvelope future = new EventEnvelope(UUID.randomUUID(), escenario.tenantId(), "SalesOrder", aggregateId, 1,
                "OrderConfirmed", 2, "corr-futura-01", null,
                "{\"orderId\":\"" + aggregateId + "\"}", Instant.now());
        assertThat(consumer.receive(future)).isEqualTo(DeliveryOutcome.DEAD_LETTERED);
        assertThat(deadLetters.letters()).hasSize(1);
        DeadLetter letter = deadLetters.letters().get(0);
        assertThat(letter.messageId()).isEqualTo(future.eventId());
        assertThat(letter.originalTopic()).isEqualTo("nexsys.ordering.order-confirmed.v1");
        assertThat(letter.error()).contains("eventVersion");
        assertThat(consumer.receive(future)).isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(deadLetters.letters()).hasSize(1);
        assertThat(contarEnTenant(escenario.tenantId(), """
                SELECT count(*) FROM inbox_message WHERE consumer = ? AND message_id = ? AND status = 'FAILED'
                """, OrderConfirmedEffectConsumer.CONSUMER, future.eventId())).isEqualTo(1);
        assertThat(contarEnTenant(escenario.tenantId(),
                "SELECT count(*) FROM audit_event WHERE resource_id = ?", aggregateId)).isZero();

        EventEnvelope current = new EventEnvelope(UUID.randomUUID(), escenario.tenantId(), "SalesOrder", aggregateId, 1,
                "OrderConfirmed", 1, "corr-futura-01", null,
                "{\"orderId\":\"" + aggregateId + "\"}", Instant.now());
        assertThat(consumer.receive(current)).isEqualTo(DeliveryOutcome.PROCESSED);
        assertThat(consumer.receive(current)).isEqualTo(DeliveryOutcome.DUPLICATE);
        assertThat(contarEnTenant(escenario.tenantId(), """
                SELECT count(*) FROM audit_event WHERE resource_id = ? AND action = ?
                """, aggregateId, OrderConfirmedEffectConsumer.EFFECT_ACTION)).isEqualTo(1);
    }

    @Test
    void el_sobre_lleva_correlation_causation_y_aggregate_version_y_todo_evento_de_negocio_tiene_tenant() {
        String correlationId = "corr-replay-" + UUID.randomUUID().toString().substring(0, 8);
        MDC.put("correlationId", correlationId);
        Escenario escenario = crearEscenario();
        UUID orderId = crearOrden(escenario);
        confirmar(escenario, orderId);

        UUID firstEventId = consultarEnTenant(escenario.tenantId(), UUID.class, """
                SELECT id FROM outbox_event WHERE aggregate_id = ? AND aggregate_version = 1
                """, orderId);
        UUID childEventId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            childEventId = outboxWriter.append(escenario.tenantId(), "SalesOrder", orderId, "OrderConfirmed", 1,
                    Map.of("orderId", orderId.toString()), correlationId, firstEventId);
        }

        publisher.reset();
        Instant now = Instant.now().plusSeconds(60);
        for (int i = 0; i < 6; i++) {
            relay.relayOnce(now);
        }

        List<EventEnvelope> chain = publisher.published().stream()
                .filter(event -> orderId.equals(event.aggregateId()))
                .toList();
        assertThat(chain).extracting(EventEnvelope::eventType)
                .containsExactly("OrderDraftCreated", "OrderPlaced", "OrderConfirmed", "OrderConfirmed");
        assertThat(chain).extracting(EventEnvelope::aggregateVersion).containsExactly(1, 2, 3, 4);
        assertThat(chain).allSatisfy(event -> {
            assertThat(event.tenantId()).isEqualTo(escenario.tenantId());
            assertThat(event.correlationId()).isEqualTo(correlationId);
            assertThat(event.partitionKey()).isEqualTo(escenario.tenantId() + ":" + orderId);
            assertThat(event.eventVersion()).isEqualTo(1);
        });
        // La peticion HTTP es la raiz de la cadena; el evento hijo declara su causa.
        assertThat(chain.subList(0, 3)).allSatisfy(event -> assertThat(event.causationId()).isNull());
        assertThat(chain.get(3).eventId()).isEqualTo(childEventId);
        assertThat(chain.get(3).causationId()).isEqualTo(firstEventId);

        assertThat(contarEnTenant(escenario.tenantId(),
                "SELECT count(*) FROM outbox_event WHERE aggregate_id = ? AND tenant_id IS DISTINCT FROM ?",
                orderId, escenario.tenantId())).isZero();
        assertThat(contarEnTenant(escenario.tenantId(), """
                SELECT count(*) FROM outbox_event WHERE aggregate_id = ? AND correlation_id = ?
                """, orderId, correlationId)).isEqualTo(4);
    }

    private record Escenario(UUID tenantId, UUID partnerId) {
    }

    private OrderConfirmedEffectConsumer consumidor() {
        return new OrderConfirmedEffectConsumer(inboxRepository, deadLetters, transactions, jdbc);
    }

    private Escenario crearEscenario() {
        String code = "R2-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID tenantId = tenantService.create(new CreateTenantRequest(
                code, "Tenant relay", TenantType.RESELLER, "COP", "America/Bogota")).id();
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
        // E6: confirmar exige ATP real; nodo y stock de sobra para el SKU sintetico de la prueba.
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
        return new Escenario(tenantId, partnerId);
    }

    private UUID crearOrden(Escenario escenario) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            return orderService.create(new CreateOrderRequest(
                            escenario.partnerId(), null, null, null, null, "COP",
                            List.of(new OrderLineRequest(SKU, 2, new BigDecimal("4250000"),
                                    new BigDecimal("510000"), BigDecimal.ZERO, 12))),
                    UUID.randomUUID().toString(), ACTOR).id();
        }
    }

    private void confirmar(Escenario escenario, UUID orderId) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(escenario.tenantId())) {
            orderService.confirm(orderId, ConfirmOrderRequest.DEFAULT, ACTOR);
        }
    }

    private String estadoEnTenant(UUID tenantId, UUID eventId) {
        return consultarEnTenant(tenantId, String.class, "SELECT status FROM outbox_event WHERE id = ?", eventId);
    }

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

    private static void enParalelo(Callable<Void> first, Callable<Void> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Void> one = pool.submit(() -> {
                ready.countDown();
                start.await();
                return first.call();
            });
            Future<Void> two = pool.submit(() -> {
                ready.countDown();
                start.await();
                return second.call();
            });
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            one.get(60, TimeUnit.SECONDS);
            two.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }
}

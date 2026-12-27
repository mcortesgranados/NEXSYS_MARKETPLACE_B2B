package com.nexsys.marketplace.inventory.api;

import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.ProductPublicationService;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.domain.ProductType;
import com.nexsys.marketplace.inventory.app.AdjustStockRequest;
import com.nexsys.marketplace.inventory.app.BackorderRequest;
import com.nexsys.marketplace.inventory.app.InventoryService;
import com.nexsys.marketplace.inventory.app.ObservePromiseRequest;
import com.nexsys.marketplace.inventory.app.RegisterNodeRequest;
import com.nexsys.marketplace.inventory.app.StockMovementRequest;
import com.nexsys.marketplace.inventory.app.StockReservationService;
import com.nexsys.marketplace.inventory.domain.Backorder;
import com.nexsys.marketplace.inventory.domain.InventoryNode;
import com.nexsys.marketplace.inventory.domain.StockItem;
import com.nexsys.marketplace.inventory.domain.StockReservation;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * E6 sobre PostgreSQL real: libro de stock ({@code sum(movements) == on_hand}), {@code 409
 * INSUFFICIENT_STOCK} al bajar de reserved + allocated + safety_stock, dos hilos con barrera por el
 * ultimo ATP (uno gana, el otro {@code 409 INSUFFICIENT_ATP}), confirm/release idempotentes, reserva
 * duplicada por linea ({@code 409 CONFLICT}), barrido de vencimiento con SKIP LOCKED, backorder solo si
 * la promesa observada lo permite, conciliacion con ADJUST y {@code ReconciliationMismatch}, y RLS.
 */
class InventoryPostgresTest extends AbstractPostgresTest {

    @Autowired
    private InventoryService inventory;

    @Autowired
    private StockReservationService reservations;

    @Autowired
    private CatalogService catalog;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductPublicationService publication;

    @Autowired
    private ManufacturerService manufacturers;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void libro_de_stock_no_sobreventa_concurrencia_y_rls() throws Exception {
        UUID tenant = crearTenant();
        UUID otro = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID nodeId;
        UUID sku;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            UUID manufacturer = manufacturers.register(new RegisterManufacturerRequest("MFR-" + s, "Fab " + s, "Marca",
                    "CO", "https://example.test", null), actor).id();
            UUID catalogId = catalog.createCatalog(new CreateCatalogRequest("Cat " + s, "COP", null), actor).id();
            UUID categoryId = catalog.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor).id();
            UUID productId = products.createProduct(new CreateProductRequest(catalogId, manufacturer, categoryId,
                    ProductType.HARDWARE, "Portátil " + s, null), actor).id();
            sku = products.addSku(productId, new AddSkuRequest("NEX-" + s, "Laptop", "unit", "standard", null, null,
                    Map.of()), actor).id();
            publication.publish(productId, actor);
            nodeId = inventory.registerNode(new RegisterNodeRequest("BOG", "Bodega Bogotá", InventoryNode.NodeType.WAREHOUSE,
                    "CO", 10), actor).getId();

            // Entrada de 2: un movimiento IN y sum(movements) == on_hand.
            StockItem recibido = inventory.receive(new StockMovementRequest(nodeId, sku, 2, "OC-1", "PO",
                    UUID.randomUUID()), actor);
            assertThat(recibido.getOnHand()).isEqualTo(2);
            assertThat(recibido.atp()).isEqualTo(2);
            assertThat(numero(tenant, "select coalesce(sum(quantity),0) from stock_movement where stock_item_id = ?",
                    recibido.getId())).isEqualTo(2L);

            // Salida de 1 y ajuste positivo con motivo; el libro sigue cuadrando.
            inventory.outbound(new StockMovementRequest(nodeId, sku, 1, "despacho", "ORDER", UUID.randomUUID()), actor);
            inventory.adjust(new AdjustStockRequest(nodeId, sku, 3, "conteo ciclico", null, null), actor);
            StockItem ajustado = inventory.getStock(nodeId, sku);
            assertThat(ajustado.getOnHand()).isEqualTo(4);
            assertThat(numero(tenant, "select coalesce(sum(quantity),0) from stock_movement where stock_item_id = ?",
                    ajustado.getId())).isEqualTo(4L);

            // Ajuste negativo que dejaria on_hand < reserved + allocated + safety_stock: 409 y sin cambios.
            assertThatThrownBy(() -> inventory.adjust(new AdjustStockRequest(nodeId, sku, -5, "merma", null, null),
                    actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.INSUFFICIENT_STOCK));
            assertThat(inventory.getStock(nodeId, sku).getOnHand()).isEqualTo(4);

            // Dejar exactamente 1 unidad de ATP para la prueba de concurrencia.
            inventory.outbound(new StockMovementRequest(nodeId, sku, 3, "despacho", "ORDER", null), actor);
            assertThat(inventory.getStock(nodeId, sku).atp()).isEqualTo(1);

            UUID orderId = UUID.randomUUID();
            UUID line1 = UUID.randomUUID();
            UUID line2 = UUID.randomUUID();
            CyclicBarrier barrier = new CyclicBarrier(2);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<Object> first = pool.submit(() -> attempt(tenant, barrier, orderId, line1, sku, actor));
                Future<Object> second = pool.submit(() -> attempt(tenant, barrier, orderId, line2, sku, actor));
                Object result1 = first.get(30, TimeUnit.SECONDS);
                Object result2 = second.get(30, TimeUnit.SECONDS);
                List<Object> results = List.of(result1, result2);
                long winners = results.stream().filter(StockReservation.class::isInstance).count();
                assertThat(winners).isEqualTo(1);
                Object loser = results.stream().filter(r -> !(r instanceof StockReservation)).findFirst().orElseThrow();
                assertThat(loser).isEqualTo(ErrorCode.INSUFFICIENT_ATP);
            } finally {
                pool.shutdownNow();
            }
            UUID winnerId = ids(tenant, "select id from stock_reservation where tenant_id = ? and status = 'HELD'",
                    tenant).get(0);
            StockReservation winner = reservations.confirm(winnerId);
            assertThat(winner.getStatus()).isEqualTo(StockReservation.Status.CONFIRMED);

            StockItem trasConfirmar = inventory.getStock(nodeId, sku);
            assertThat(trasConfirmar.getOnHand()).isEqualTo(1);
            assertThat(trasConfirmar.getReserved()).isZero();
            assertThat(trasConfirmar.getAllocated()).isEqualTo(1);
            // Confirmar dos veces es idempotente; liberar dos veces no libera dos veces.
            assertThat(reservations.confirm(winner.getId()).getStatus()).isEqualTo(StockReservation.Status.CONFIRMED);
            assertThat(reservations.release(winner.getId())).isTrue();
            assertThat(reservations.release(winner.getId())).isFalse();
            StockItem liberado = inventory.getStock(nodeId, sku);
            assertThat(liberado.getAllocated()).isZero();
            assertThat(liberado.atp()).isEqualTo(1);

            // Reserva duplicada activa para la misma linea: 409 CONFLICT.
            UUID line3 = UUID.randomUUID();
            reservations.reserve(orderId, line3, sku, 1, actor);
            assertThatThrownBy(() -> reservations.reserve(orderId, line3, sku, 1, actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(ErrorCode.CONFLICT));

            // Se libera la reserva de line3 para volver a tener 1 unidad de ATP.
            UUID line3Reservation = ids(tenant, "select id from stock_reservation where tenant_id = ? and status = 'HELD'",
                    tenant).get(0);
            assertThat(reservations.release(line3Reservation)).isTrue();

            long liberadosAntes = numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'InventoryReleased'",
                    tenant);

            // Vencimiento: se fuerza expires_at en el pasado y el barrido libera una sola vez.
            UUID expiring = reservations.reserve(orderId, UUID.randomUUID(), sku, 1, actor).getId();
            transactions.executeWithoutResult(status -> {
                jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
                jdbc.update("update stock_reservation set expires_at = now() - interval '1 minute' where id = ?", expiring);
            });
            assertThat(reservations.expireDue(500)).isEqualTo(1);
            assertThat(reservations.expireDue(500)).isZero();
            assertThat(texto(tenant, "select status from stock_reservation where id = ?", expiring)).isEqualTo("EXPIRED");
            assertThat(inventory.getStock(nodeId, sku).getReserved()).isZero();
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'InventoryReleased'",
                    tenant)).isEqualTo(liberadosAntes + 1);

            // Backorder: sin ATP y sin permiso -> 409 BACKORDER_NOT_ALLOWED; con promesa observada, se crea.
            UUID order2 = UUID.randomUUID();
            UUID line4 = UUID.randomUUID();
            UUID line5 = UUID.randomUUID();
            reservations.reserve(order2, line4, sku, 1, actor);
            assertThatThrownBy(() -> reservations.reserve(order2, line5, sku, 1, actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.INSUFFICIENT_ATP));
            assertThatThrownBy(() -> reservations.createBackorder(new BackorderRequest(order2, line5, sku, 1, "sin stock"),
                    actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.BACKORDER_NOT_ALLOWED));
            inventory.observe(new ObservePromiseRequest(nodeId, sku, 0, 3, true, "WMS"), actor);
            Backorder backorder = reservations.createBackorder(new BackorderRequest(order2, line5, sku, 1,
                    "reposicion"), actor);
            assertThat(backorder.getStatus()).isEqualTo(Backorder.Status.OPEN);
            inventory.receive(new StockMovementRequest(nodeId, sku, 1, "reposicion", "PO", null), actor);
            assertThat(reservations.resolveBackorders(order2, actor)).hasSize(1);
            assertThat(reservations.resolveBackorders(order2, actor)).isEmpty();

            // Conciliacion: se inyecta una diferencia en on_hand y el reconciliador la corrige con un ADJUST.
            StockItem antes = inventory.getStock(nodeId, sku);
            transactions.executeWithoutResult(status -> {
                jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
                jdbc.update("update stock_item set on_hand = on_hand + 2 where id = ?", antes.getId());
            });
            assertThat(inventory.reconcile(tenant)).isEqualTo(1);
            StockItem conciliado = inventory.getStock(nodeId, sku);
            assertThat(conciliado.getOnHand()).isEqualTo(antes.getOnHand());
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'ReconciliationMismatch'",
                    tenant)).isEqualTo(1L);
        }

        // RLS: el otro tenant no ve stock, reservas ni movimientos.
        assertThat(contar(otro, "select count(*) from stock_item")).isZero();
        assertThat(contar(otro, "select count(*) from stock_reservation")).isZero();
        assertThat(contar(otro, "select count(*) from stock_movement")).isZero();
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, otro.toString());
            jdbc.update("insert into inventory_node (id, tenant_id, code, name, type) values (?, ?, 'X', 'X', 'WAREHOUSE')",
                    UUID.randomUUID(), tenant);
        })).isInstanceOf(RuntimeException.class);
    }

    private Object attempt(UUID tenant, CyclicBarrier barrier, UUID orderId, UUID lineId, UUID sku, UUID actor)
            throws Exception {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            barrier.await(15, TimeUnit.SECONDS);
            return reservations.reserve(orderId, lineId, sku, 1, actor);
        } catch (DomainException error) {
            return error.errorCode();
        }
    }

    private long numero(UUID tenantId, String sql, Object... args) {
        Number value = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Number.class, args);
        });
        return value == null ? 0L : value.longValue();
    }

    private String texto(UUID tenantId, String sql, Object... args) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, String.class, args);
        });
    }

    private List<UUID> ids(UUID tenantId, String sql, Object... args) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForList(sql, UUID.class, args);
        });
    }

    private int contar(UUID tenantId, String sql) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class);
        });
        return count == null ? 0 : count;
    }

    private UUID crearTenant() {
        String code = "INV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant INV", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }
}

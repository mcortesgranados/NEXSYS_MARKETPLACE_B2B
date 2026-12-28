package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.ProductPublicationService;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.domain.ProductType;
import com.nexsys.marketplace.inventory.app.InventoryService;
import com.nexsys.marketplace.inventory.app.ObservePromiseRequest;
import com.nexsys.marketplace.inventory.app.RegisterNodeRequest;
import com.nexsys.marketplace.inventory.app.StockMovementRequest;
import com.nexsys.marketplace.inventory.app.BackorderRequest;
import com.nexsys.marketplace.inventory.app.StockReservationService;
import com.nexsys.marketplace.inventory.domain.Backorder;
import com.nexsys.marketplace.inventory.domain.InventoryNode;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.ordering.app.BackorderAllocationHandler;
import com.nexsys.marketplace.ordering.app.ConfirmOrderRequest;
import com.nexsys.marketplace.ordering.app.CreateOrderRequest;
import com.nexsys.marketplace.ordering.app.CreditAccountRequest;
import com.nexsys.marketplace.ordering.app.CreditService;
import com.nexsys.marketplace.ordering.app.OrderLineRequest;
import com.nexsys.marketplace.ordering.app.OrderResponse;
import com.nexsys.marketplace.ordering.app.OrderService;
import com.nexsys.marketplace.ordering.app.PurchaseOrderResponse;
import com.nexsys.marketplace.ordering.app.PurchaseOrderService;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.DeliveryOutcome;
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
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-28 sobre PostgreSQL real: PO SUPPLIER emitidas al asignar (CONFIRMED -> ALLOCATED) con RLS por
 * tenant, proveedor inactivo con 409 SUPPLIER_INACTIVE y rollback completo, asignacion duplicada 409 y
 * el backorder resuelto por inventario cuyo InventoryReserved procesa el consumidor de Ordering (inbox
 * con ON CONFLICT) para dejar la linea HELD y la orden ALLOCATED.
 */
class PurchaseOrderPostgresTest extends AbstractPostgresTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private CreditService creditService;

    @Autowired
    private PurchaseOrderService purchaseOrders;

    @Autowired
    private PartnerService partners;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private InventoryService inventory;

    @Autowired
    private StockReservationService reservations;

    @Autowired
    private BackorderAllocationHandler backorderAllocationHandler;

    @Autowired
    private CatalogService catalog;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductPublicationService publication;

    @Autowired
    private ManufacturerService manufacturers;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void asignar_emite_po_por_proveedor_y_rls_aisla_las_ordenes_de_compra() {
        UUID tenant = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID partner = registrarPartner(tenant, actor);
        UUID skuA = UUID.randomUUID();
        UUID skuB = UUID.randomUUID();
        UUID proveedorA = insertarProveedor(tenant, "PRV-A", "ACTIVE");
        UUID proveedorB = insertarProveedor(tenant, "PRV-B", "ACTIVE");
        insertarProductoProveedor(tenant, proveedorA, skuA, "100.0000", "COP");
        insertarProductoProveedor(tenant, proveedorB, skuB, "200.0000", "COP");

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            creditService.openOrChangeLimit(partner, new CreditAccountRequest("COP", new BigDecimal("100000000")));
            UUID orderId = orderService.create(new CreateOrderRequest(partner, null, null, null, null, "COP",
                            List.of(new OrderLineRequest(skuA, 2, new BigDecimal("1000"), BigDecimal.ZERO,
                                            BigDecimal.ZERO, 12),
                                    new OrderLineRequest(skuB, 1, new BigDecimal("2000"), BigDecimal.ZERO,
                                            BigDecimal.ZERO, 12))),
                    UUID.randomUUID().toString(), actor).id();

            // Sin stock y con backorder autorizado: las dos lineas quedan en BACKORDER y la orden CONFIRMED.
            OrderResponse confirmada = orderService.confirm(orderId, new ConfirmOrderRequest(true, "backorder"),
                    actor);
            assertThat(confirmada.status()).isEqualTo("CONFIRMED");
            assertThat(confirmada.lines()).extracting("status").containsOnly("BACKORDER");
            assertThat(confirmada.total()).isEqualByComparingTo("4000");

            OrderResponse asignada = orderService.allocate(orderId, actor);
            assertThat(asignada.status()).isEqualTo("ALLOCATED");
            assertThat(asignada.history()).hasSize(4);

            List<PurchaseOrderResponse> emitidas = purchaseOrders.list(orderId);
            assertThat(emitidas).hasSize(2);
            assertThat(emitidas).extracting(PurchaseOrderResponse::type).containsOnly("SUPPLIER");
            assertThat(emitidas).extracting(PurchaseOrderResponse::status).containsOnly("DRAFT");
            assertThat(emitidas).extracting(PurchaseOrderResponse::poNumber).doesNotHaveDuplicates();
            assertThat(emitidas).allSatisfy(po -> {
                assertThat(po.poNumber()).startsWith("PO-");
                assertThat(po.orderId()).isEqualTo(orderId);
                assertThat(po.lines()).hasSize(1);
                assertThat(po.lines().get(0).orderLineId()).isNotNull();
            });
            PurchaseOrderResponse poA = emitidas.stream().filter(po -> proveedorA.equals(po.supplierId()))
                    .findFirst().orElseThrow();
            PurchaseOrderResponse poB = emitidas.stream().filter(po -> proveedorB.equals(po.supplierId()))
                    .findFirst().orElseThrow();
            assertThat(poA.total()).isEqualByComparingTo("200.0000");
            assertThat(poB.total()).isEqualByComparingTo("200.0000");
            assertThat(purchaseOrders.get(poA.id()).poNumber()).isEqualTo(poA.poNumber());

            // Todas las lineas estan en backorder: no se creo ningun cumplimiento todavia.
            assertThat(enTenant(tenant, () -> jdbc.queryForObject(
                    "select count(*) from order_fulfillment where order_id = ?", Integer.class, orderId))).isZero();
            assertThat(enTenant(tenant, () -> jdbc.queryForObject("select count(*) from outbox_event "
                    + "where tenant_id = ? and event_type = 'PurchaseOrderIssued'", Integer.class, tenant))).isEqualTo(2);
            assertThat(enTenant(tenant, () -> jdbc.queryForObject("select count(*) from outbox_event "
                    + "where aggregate_id = ? and event_type = 'OrderAllocated'", Integer.class, orderId))).isEqualTo(1);

            // Asignar otra vez es transicion ilegal y no emite mas PO.
            assertThatThrownBy(() -> orderService.allocate(orderId, actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION));
            assertThat(enTenant(tenant, () -> jdbc.queryForObject("select count(*) from purchase_order "
                    + "where tenant_id = ?", Integer.class, tenant))).isEqualTo(2);
        }

        // RLS: otro tenant no ve ninguna orden de compra.
        UUID otro = crearTenant();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThat(purchaseOrders.list(null)).isEmpty();
            assertThat(purchaseOrders.list(UUID.randomUUID())).isEmpty();
        }
        assertThat(enTenant(otro, () -> jdbc.queryForObject("select count(*) from purchase_order", Integer.class)))
                .isZero();
        assertThat(enTenant(otro, () -> jdbc.queryForObject("select count(*) from purchase_order_line", Integer.class)))
                .isZero();
    }

    @Test
    void proveedor_inactivo_es_409_y_no_deja_po_ni_asignacion() {
        UUID tenant = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID partner = registrarPartner(tenant, actor);
        UUID skuA = UUID.randomUUID();
        UUID skuB = UUID.randomUUID();
        UUID proveedorA = insertarProveedor(tenant, "PRV-A", "ACTIVE");
        UUID proveedorB = insertarProveedor(tenant, "PRV-B", "INACTIVE");
        insertarProductoProveedor(tenant, proveedorA, skuA, "100.0000", "COP");
        insertarProductoProveedor(tenant, proveedorB, skuB, "200.0000", "COP");

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            creditService.openOrChangeLimit(partner, new CreditAccountRequest("COP", new BigDecimal("100000000")));
            UUID orderId = orderService.create(new CreateOrderRequest(partner, null, null, null, null, "COP",
                            List.of(new OrderLineRequest(skuA, 1, new BigDecimal("1000"), BigDecimal.ZERO,
                                            BigDecimal.ZERO, 12),
                                    new OrderLineRequest(skuB, 1, new BigDecimal("2000"), BigDecimal.ZERO,
                                            BigDecimal.ZERO, 12))),
                    UUID.randomUUID().toString(), actor).id();
            orderService.confirm(orderId, new ConfirmOrderRequest(true, "backorder"), actor);

            assertThatThrownBy(() -> orderService.allocate(orderId, actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.SUPPLIER_INACTIVE));

            assertThat(orderService.get(orderId).status()).isEqualTo("CONFIRMED");
            assertThat(purchaseOrders.list(orderId)).isEmpty();
            assertThat(enTenant(tenant, () -> jdbc.queryForObject("select count(*) from outbox_event "
                    + "where tenant_id = ? and event_type = 'PurchaseOrderIssued'", Integer.class, tenant))).isZero();
            assertThat(enTenant(tenant, () -> jdbc.queryForObject("select count(*) from outbox_event "
                    + "where aggregate_id = ? and event_type = 'OrderAllocated'", Integer.class, orderId))).isZero();
        }
    }

    @Test
    void backorder_resuelto_el_consumidor_deja_la_linea_held_y_asigna_la_orden() {
        UUID tenant = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID partner = registrarPartner(tenant, actor);

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            // availability_promise y stock_item tienen FK al SKU: se crea un catalogo/producto/SKU reales.
            String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            UUID manufacturer = manufacturers.register(new RegisterManufacturerRequest("MFR-" + s, "Fab " + s, "Marca",
                    "CO", "https://example.test", null), actor).id();
            UUID catalogId = catalog.createCatalog(new CreateCatalogRequest("Cat " + s, "COP", null), actor).id();
            UUID categoryId = catalog.createCategory(catalogId, new CreateCategoryRequest("Portatiles", null), actor).id();
            UUID productId = products.createProduct(new CreateProductRequest(catalogId, manufacturer, categoryId,
                    ProductType.HARDWARE, "Portatil " + s, null), actor).id();
            UUID sku = products.addSku(productId, new AddSkuRequest("NEX-" + s, "Laptop", "unit", "standard", null, null,
                    Map.of()), actor).id();
            publication.publish(productId, actor);

            creditService.openOrChangeLimit(partner, new CreditAccountRequest("COP", new BigDecimal("100000000")));
            InventoryNode node = inventory.registerNode(new RegisterNodeRequest("NODO-1", "Nodo central",
                    InventoryNode.NodeType.WAREHOUSE, "CO", 1), actor);
            inventory.observe(new ObservePromiseRequest(node.getId(), sku, 0, 3, true, "WMS"), actor);

            UUID orderId = orderService.create(new CreateOrderRequest(partner, null, null, null, null, "COP",
                            List.of(new OrderLineRequest(sku, 2, new BigDecimal("4250000"), new BigDecimal("510000"),
                                    BigDecimal.ZERO, 12))),
                    UUID.randomUUID().toString(), actor).id();
            OrderResponse confirmada = orderService.confirm(orderId, new ConfirmOrderRequest(true, "backorder"), actor);
            assertThat(confirmada.status()).isEqualTo("CONFIRMED");
            assertThat(confirmada.lines().get(0).status()).isEqualTo("BACKORDER");
            UUID orderLineId = confirmada.lines().get(0).id();

            reservations.createBackorder(new BackorderRequest(orderId, orderLineId, sku, 2, "reposicion"), actor);
            assertThat(reservations.resolveBackorders(orderId, actor)).isEmpty();

            inventory.receive(new StockMovementRequest(node.getId(), sku, 2, "llegada", "PO", null), actor);
            List<Backorder> resueltos = reservations.resolveBackorders(orderId, actor);
            assertThat(resueltos).hasSize(1);
            assertThat(resueltos.get(0).getStatus()).isEqualTo(Backorder.Status.RESOLVED);

            EventEnvelope envelope = ultimoInventoryReserved(tenant, orderLineId);
            assertThat(backorderAllocationHandler.receive(envelope)).isEqualTo(DeliveryOutcome.PROCESSED);

            OrderResponse asignada = orderService.get(orderId);
            assertThat(asignada.status()).isEqualTo("ALLOCATED");
            assertThat(asignada.lines().get(0).status()).isEqualTo("HELD");
            assertThat(asignada.lines().get(0).reservationId()).isNotNull();
            assertThat(asignada.history()).hasSize(4);
            assertThat(enTenant(tenant, () -> jdbc.queryForObject("select count(*) from outbox_event "
                    + "where aggregate_id = ? and event_type = 'OrderAllocated'", Integer.class, orderId))).isEqualTo(1);

            // Reentrega del mismo evento: el inbox la descarta y no duplica OrderAllocated.
            assertThat(backorderAllocationHandler.receive(envelope)).isEqualTo(DeliveryOutcome.DUPLICATE);
            assertThat(enTenant(tenant, () -> jdbc.queryForObject("select count(*) from outbox_event "
                    + "where aggregate_id = ? and event_type = 'OrderAllocated'", Integer.class, orderId))).isEqualTo(1);
        }
    }

    private EventEnvelope ultimoInventoryReserved(UUID tenant, UUID orderLineId) {
        Map<String, Object> row = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            return jdbc.queryForMap("select id, tenant_id, aggregate_type, aggregate_id, aggregate_version, "
                            + "event_type, event_version, correlation_id, causation_id, payload, occurred_at "
                            + "from outbox_event where tenant_id = ? and event_type = 'InventoryReserved' "
                            + "and payload::text like ? order by occurred_at desc limit 1",
                    tenant, "%" + orderLineId + "%");
        });
        String payload = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
            return jdbc.queryForObject("select payload from outbox_event where id = ?", String.class, row.get("id"));
        });
        Object occurred = row.get("occurred_at");
        Instant occurredAt = occurred instanceof OffsetDateTime offset ? offset.toInstant()
                : ((Timestamp) occurred).toInstant();
        return new EventEnvelope(
                (UUID) row.get("id"),
                (UUID) row.get("tenant_id"),
                (String) row.get("aggregate_type"),
                (UUID) row.get("aggregate_id"),
                ((Number) row.get("aggregate_version")).intValue(),
                (String) row.get("event_type"),
                ((Number) row.get("event_version")).intValue(),
                (String) row.get("correlation_id"),
                (UUID) row.get("causation_id"),
                payload,
                occurredAt);
    }

    private <T> T enTenant(UUID tenant, java.util.function.Supplier<T> work) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            return transactions.execute(status -> work.get());
        }
    }

    private void insertarProveedorEn(UUID tenant, UUID supplier, String code, String status) {
        enTenant(tenant, () -> jdbc.update("insert into supplier (id, tenant_id, code, legal_name, type, status, "
                + "country, created_at, version) values (?, ?, ?, 'Proveedor test', 'DISTRIBUTOR', ?, 'CO', now(), 0)",
                supplier, tenant, code, status));
    }

    private UUID insertarProveedor(UUID tenant, String code, String status) {
        UUID supplier = UUID.randomUUID();
        // El codigo es unico por tenant, pero estas pruebas comparten la base: sufijo aleatorio.
        insertarProveedorEn(tenant, supplier, code + "-" + supplier.toString().substring(0, 4), status);
        return supplier;
    }

    private void insertarProductoProveedor(UUID tenant, UUID supplier, UUID sku, String unitCost, String currency) {
        UUID id = UUID.randomUUID();
        enTenant(tenant, () -> jdbc.update("insert into supplier_product (id, tenant_id, supplier_id, sku_id, "
                        + "supplier_sku, name, unit_cost, currency, lead_time_days, minimum_quantity, status, "
                        + "created_at, version) values (?, ?, ?, ?, ?, 'Producto proveedor', ?, ?, 3, 1, 'ACTIVE', now(), 0)",
                id, tenant, supplier, sku, "SKU-" + id.toString().substring(0, 8), new BigDecimal(unitCost), currency));
    }

    private UUID registrarPartner(UUID tenant, UUID actor) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            return partners.register(new RegisterPartnerRequest("CP-" + s, "Partner " + s, PartnerType.RESELLER,
                    "GOLD", new BigDecimal("1000000"), "COP", null, "CO", "ENTERPRISE", 30), actor).id();
        }
    }

    private UUID crearTenant() {
        String code = "POD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant POD", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }
}

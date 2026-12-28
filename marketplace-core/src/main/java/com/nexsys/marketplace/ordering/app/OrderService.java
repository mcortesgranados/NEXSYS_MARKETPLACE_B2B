package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.CreditStatus;
import com.nexsys.marketplace.ordering.domain.LineStatus;
import com.nexsys.marketplace.ordering.domain.OrderLineDraft;
import com.nexsys.marketplace.ordering.domain.OrderShipmentPort;
import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderLine;
import com.nexsys.marketplace.ordering.domain.SalesOrderRepository;
import com.nexsys.marketplace.ordering.domain.SalesOrderStatus;
import com.nexsys.marketplace.ordering.domain.StockReservationPort;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Casos de uso de la orden de venta (WF-26): crear, consultar, confirmar y cancelar.
 *
 * <p>Cada comando escribe su cambio de estado, su fila en {@code order_status_history} y su evento de
 * outbox ({@code OrderDraftCreated} al crear el borrador, {@code OrderPlaced} al pasar a
 * {@code PENDING_VALIDATION}, {@code OrderConfirmed}, {@code OrderCancelled}, {@code InventoryReleased})
 * en la misma transaccion. {@code confirm} y {@code cancel} se ejecutan bajo
 * {@link OptimisticRetryExecutor}: si otra solicitud modifico la orden, se relee y se reevalua el
 * comando; si el conflicto persiste, {@code 409 CONCURRENT_MODIFICATION}.</p>
 *
 * <p>Alcance de este corte: las reservas de stock usan el adaptador real de inventario (E6) y el cupo de
 * credito el libro {@code credit_account} (WF-27, {@link CreditService}); la creacion desde cotizacion
 * aceptada vive en {@link QuoteConversionService} (WF-25).</p>
 */
@Service
public class OrderService {

    static final int EVENT_VERSION = 1;
    /** Actor de sistema para transiciones disparadas por consumidores (mismo valor que ActorId.SYSTEM). */
    static final UUID SYSTEM_ACTOR = new UUID(0L, 0L);
    static final String AGGREGATE_TYPE = "SalesOrder";

    private final SalesOrderRepository orders;
    private final OutboxWriter outboxWriter;
    private final CreditService creditService;
    private final PurchaseOrderService purchaseOrderService;
    private final StockReservationPort reservationPort;
    private final OrderShipmentPort shipmentPort;
    private final TransactionTemplate transactions;
    private final OptimisticRetryExecutor retryExecutor;

    public OrderService(SalesOrderRepository orders, OutboxWriter outboxWriter, CreditService creditService,
                        PurchaseOrderService purchaseOrderService, StockReservationPort reservationPort,
                        OrderShipmentPort shipmentPort, TransactionTemplate transactions,
                        OptimisticRetryExecutor retryExecutor) {
        this.orders = orders;
        this.outboxWriter = outboxWriter;
        this.creditService = creditService;
        this.purchaseOrderService = purchaseOrderService;
        this.reservationPort = reservationPort;
        this.shipmentPort = shipmentPort;
        this.transactions = transactions;
        this.retryExecutor = retryExecutor;
    }

    /**
     * Crea la orden en {@code DRAFT}. El {@code Idempotency-Key} lo valida y consume el filtro HTTP
     * (WF-29); aqui solo se exige que venga y se persiste en la orden para trazabilidad.
     */
    public OrderResponse create(CreateOrderRequest request, String idempotencyKey, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        String key = idempotencyKey == null ? null : idempotencyKey.trim();
        if (key == null || key.isEmpty()) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED, "La cabecera Idempotency-Key es obligatoria");
        }
        return transactions.execute(status -> {
            List<OrderLineDraft> drafts = request.lines().stream().map(OrderLineRequest::toDraft).toList();
            SalesOrder order = SalesOrder.create(
                    tenantId,
                    request.partnerId(),
                    request.endCustomerId(),
                    request.quoteId(),
                    request.quoteVersionId(),
                    request.customerPoId(),
                    request.currency(),
                    key,
                    drafts,
                    actorId);
            SalesOrder saved = orders.save(order);
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "OrderDraftCreated", EVENT_VERSION,
                    payload(saved, null));
            return OrderResponse.from(saved);
        });
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id) {
        return OrderResponse.from(load(id));
    }

    /**
     * Listado de ordenes del tenant para el portal (FE-05): filtro opcional por estado y paginacion
     * page/size (size 1..100). Mismo contrato que {@code QuoteService.list}: mas recientes primero y
     * filtro en memoria, sin exponer ordenes de otro tenant.
     */
    @Transactional(readOnly = true)
    public OrderPageResponse list(String status, Integer page, Integer size) {
        UUID tenantId = TenantContextHolder.require();
        int effectivePage = page == null ? 0 : page;
        int effectiveSize = size == null ? 20 : size;
        if (effectivePage < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "page debe ser mayor o igual a 0");
        }
        if (effectiveSize < 1 || effectiveSize > 100) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "size debe estar entre 1 y 100");
        }
        String filter = status == null || status.isBlank() ? null : status.trim().toUpperCase(java.util.Locale.ROOT);
        if (filter != null) {
            try {
                SalesOrderStatus.valueOf(filter);
            } catch (IllegalArgumentException error) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "status desconocido: " + status);
            }
        }
        List<SalesOrder> all = orders.findByTenantIdOrderByCreatedAtDesc(tenantId);
        List<SalesOrder> filtered = filter == null ? all
                : all.stream().filter(order -> order.getStatus().name().equals(filter)).toList();
        long total = filtered.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) effectiveSize);
        List<OrderSummaryResponse> items = filtered.stream().skip((long) effectivePage * effectiveSize)
                .limit(effectiveSize)
                .map(order -> new OrderSummaryResponse(order.getId(), order.getPartnerId(), order.getStatus().name(),
                        order.getCurrency(), order.getTotal().toPlainString(), order.getCreditStatus().name(),
                        order.getQuoteId(), order.getCreatedAt().toString()))
                .toList();
        return new OrderPageResponse(items, effectivePage, effectiveSize, total, totalPages);
    }

    /** Confirma la orden: valida credito y reserva por linea, y la deja en {@code CONFIRMED}. */
    @com.nexsys.marketplace.shared.audit.Audited(action = "OrderConfirmed", resourceType = "SalesOrder")
    public OrderResponse confirm(UUID id, ConfirmOrderRequest request, UUID actorId) {
        return retryExecutor.execute(() -> transactions.execute(status -> {
            SalesOrder order = load(id);
            UUID tenantId = order.getTenantId();
            if (order.getStatus() == SalesOrderStatus.DRAFT) {
                order.submit(actorId, "Envio a validacion");
                outboxWriter.append(tenantId, AGGREGATE_TYPE, order.getId(), "OrderPlaced", EVENT_VERSION,
                        payload(order, null));
            }
            if (order.getStatus() != SalesOrderStatus.PENDING_VALIDATION) {
                throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                        "Solo una orden en PENDING_VALIDATION puede confirmarse; estado actual: " + order.getStatus());
            }
            // WF-27: el cupo se reserva en esta misma transaccion y con la fila bloqueada; si la orden excede
            // el disponible (409 CREDIT_LIMIT_EXCEEDED), el partner esta bloqueado (409 PARTNER_BLOCKED) o la
            // moneda no es la del cupo (422), no se reserva stock ni se confirma nada.
            if (order.getTotal().signum() > 0) {
                creditService.reserve(tenantId, order.getPartnerId(), order.getTotal(), order.getCurrency());
            }
            Map<UUID, UUID> reservationsByLine = new LinkedHashMap<>();
            for (SalesOrderLine line : order.getLines()) {
                if (line.getStatus() != LineStatus.OPEN) {
                    continue;
                }
                reservationPort.reserve(tenantId, line.getId(), line.getSkuId(), line.getQuantity())
                        .ifPresent(reservationId -> reservationsByLine.put(line.getId(), reservationId));
            }
            order.confirm(true, request.backorderAuthorized(), reservationsByLine, actorId, request.reason());
            SalesOrder saved = orders.save(order);
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "OrderConfirmed", EVENT_VERSION,
                    payload(saved, request.reason()));
            return OrderResponse.from(saved);
        }));
    }

    /** Cancela la orden, libera sus reservas y devuelve el cupo consumido. */
    @com.nexsys.marketplace.shared.audit.Audited(action = "OrderCancelled", resourceType = "SalesOrder")
    public OrderResponse cancel(UUID id, CancelOrderRequest request, UUID actorId) {
        return retryExecutor.execute(() -> transactions.execute(status -> {
            SalesOrder order = load(id);
            UUID tenantId = order.getTenantId();
            if (shipmentPort.hasDispatchedShipment(order.getId())) {
                // WF-39 / 05 §6.2: despues de despachar no se cancela; la via es un RMA sobre lo entregado.
                throw new DomainException(ErrorCode.ORDER_ALREADY_SHIPPED,
                        "La orden ya fue despachada; no se cancela: abre un RMA sobre lo entregado");
            }
            CreditStatus creditBefore = order.getCreditStatus();
            List<UUID> releasedReservations = order.cancel(actorId, request.reason());
            SalesOrder saved = orders.save(order);
            if (creditBefore == CreditStatus.APPROVED) {
                // WF-27: cancelar devuelve el cupo reservado por la orden.
                creditService.release(tenantId, saved.getPartnerId(), saved.getTotal(), saved.getCurrency());
            }
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "OrderCancelled", EVENT_VERSION,
                    payload(saved, request.reason()));
            if (!releasedReservations.isEmpty()) {
                for (UUID reservationId : releasedReservations) {
                    reservationPort.release(tenantId, reservationId);
                }
                Map<String, Object> releasedPayload = new LinkedHashMap<>();
                releasedPayload.put("orderId", saved.getId().toString());
                releasedPayload.put("reason", "ORDER_CANCELLED");
                releasedPayload.put("reservationIds", releasedReservations.stream().map(UUID::toString).toList());
                outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "InventoryReleased", EVENT_VERSION,
                        releasedPayload);
            }
            return OrderResponse.from(saved);
        }));
    }

    /**
     * WF-28: asigna la orden ({@code CONFIRMED -> ALLOCATED}) creando un cumplimiento por linea con
     * inventario sin tocar contadores (la reserva ya paso a la orden al confirmar) y emite las ordenes
     * de compra por proveedor ({@code PurchaseOrderIssued}); deja {@code OrderAllocated} en el outbox.
     */
    @com.nexsys.marketplace.shared.audit.Audited(action = "OrderAllocated", resourceType = "SalesOrder")
    public OrderResponse allocate(UUID id, UUID actorId) {
        return retryExecutor.execute(() -> transactions.execute(status -> {
            SalesOrder order = load(id);
            UUID tenantId = order.getTenantId();
            order.allocate(actorId, "Asignacion de cumplimientos");
            SalesOrder saved = orders.save(order);
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "OrderAllocated", EVENT_VERSION,
                    payload(saved, null));
            purchaseOrderService.issueSupplierOrders(saved, actorId);
            return OrderResponse.from(saved);
        }));
    }

    /**
     * WF-28 / InventoryReserved: llega stock para una linea en {@code BACKORDER}. La linea pasa a
     * {@code HELD} con la reserva y, cuando ya no queda ninguna en backorder, la orden se asigna
     * ({@code CONFIRMED -> ALLOCATED}) con {@code OrderAllocated}. Idempotente: si la linea no esta en
     * backorder (o la orden ya no esta CONFIRMED) no cambia nada.
     */
    @Transactional
    public boolean applyBackorderReservation(UUID orderLineId, UUID reservationId) {
        SalesOrder order = orders.findByLineId(orderLineId).orElse(null);
        if (order == null || !order.applyBackorderReservation(orderLineId, reservationId)) {
            return false;
        }
        SalesOrder saved = orders.save(order);
        if (!saved.hasBackorders()) {
            saved.allocate(SYSTEM_ACTOR, "Backorder resuelto");
            saved = orders.save(saved);
            outboxWriter.append(saved.getTenantId(), AGGREGATE_TYPE, saved.getId(), "OrderAllocated", EVENT_VERSION,
                    payload(saved, "Backorder resuelto"));
        }
        return true;
    }

    /**
     * Puente de E9: marca la orden como {@code FULFILLED} cuando todos sus cumplimientos estan listos.
     * WF-38 reemplazara este disparo manual por la entrega logistica real.
     */
    @com.nexsys.marketplace.shared.audit.Audited(action = "OrderFulfilled", resourceType = "SalesOrder")
    public OrderResponse fulfill(UUID id, UUID actorId) {
        return retryExecutor.execute(() -> transactions.execute(status -> {
            SalesOrder order = load(id);
            UUID tenantId = order.getTenantId();
            order.markFulfilled(actorId, "Cumplimiento confirmado");
            SalesOrder saved = orders.save(order);
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "OrderFulfilled", EVENT_VERSION,
                    payload(saved, null));
            return OrderResponse.from(saved);
        }));
    }

    /**
     * WF-38: aplica la entrega de un envio ({@code ShipmentDelivered}). Suma lo entregado a cada linea y
     * mueve la orden a {@code PARTIALLY_FULFILLED} (emite {@code OrderPartiallyFulfilled}) o a
     * {@code FULFILLED} (emite {@code OrderFulfilled}, que dispara la facturacion). La llama el
     * consumidor de inbox {@link ShipmentDeliveredHandler}: un evento repetido no llega aqui y una
     * entrega que exceda lo pedido la rechaza el propio agregado.
     */
    @Transactional
    public SalesOrderStatus applyShipmentDelivery(UUID orderId, Map<UUID, Integer> deliveredByLine, UUID actorId) {
        SalesOrder order = load(orderId);
        UUID tenantId = order.getTenantId();
        SalesOrderStatus before = order.getStatus();
        order.applyDelivery(deliveredByLine, actorId == null ? SYSTEM_ACTOR : actorId, "Entrega logistica");
        SalesOrder saved = orders.save(order);
        if (saved.getStatus() == SalesOrderStatus.PARTIALLY_FULFILLED
                && before != SalesOrderStatus.PARTIALLY_FULFILLED) {
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "OrderPartiallyFulfilled", EVENT_VERSION,
                    payload(saved, "Entrega parcial"));
        }
        if (saved.getStatus() == SalesOrderStatus.FULFILLED && before != SalesOrderStatus.FULFILLED) {
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "OrderFulfilled", EVENT_VERSION,
                    payload(saved, "Entrega logistica completa"));
        }
        return saved.getStatus();
    }

    /**
     * WF-39: pasa la orden a {@code RETURNED} cuando el RMA devolvio todo lo entregado. Idempotente:
     * una orden ya {@code RETURNED} no repite la transicion ni la historia.
     */
    @Transactional
    public void markReturned(UUID orderId, UUID actorId, String reason) {
        SalesOrder order = load(orderId);
        if (order.getStatus() == SalesOrderStatus.RETURNED) {
            return;
        }
        order.markReturned(actorId == null ? SYSTEM_ACTOR : actorId, reason);
        orders.save(order);
    }

    /**
     * WF-28: registra la orden de compra del cliente (documento {@code CUSTOMER} de referencia) sobre una
     * orden existente. No altera totales, lineas ni estado de la orden interna.
     */
    @Transactional
    public PurchaseOrderResponse recordCustomerOrder(UUID id, String externalRef, UUID actorId) {
        SalesOrder order = load(id);
        return purchaseOrderService.issueCustomerOrder(order, externalRef, actorId);
    }

    private SalesOrder load(UUID id) {
        return orders.findById(id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Orden no encontrada: " + id));
    }

    /** Sobre comun de los eventos de la orden; lo reutiliza la conversion de cotizacion (WF-25). */
    static Map<String, Object> payload(SalesOrder order, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", order.getId().toString());
        payload.put("partnerId", order.getPartnerId().toString());
        payload.put("status", order.getStatus().name());
        payload.put("currency", order.getCurrency());
        payload.put("total", order.getTotal());
        payload.put("lineCount", order.getLines().size());
        if (reason != null && !reason.isBlank()) {
            payload.put("reason", reason.trim());
        }
        return payload;
    }
}

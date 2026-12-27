package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.CreditCheckPort;
import com.nexsys.marketplace.ordering.domain.LineStatus;
import com.nexsys.marketplace.ordering.domain.OrderLineDraft;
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
 * <p>Alcance de este corte: las reservas y el credito se consultan por puertos con stubs documentados
 * ({@code StubStockReservationAdapter}, {@code StubCreditCheckAdapter}) porque E6/E7 y WF-27 no existen
 * todavia; la creacion desde cotizacion (WF-25) espera a E7.</p>
 */
@Service
public class OrderService {

    static final int EVENT_VERSION = 1;
    static final String AGGREGATE_TYPE = "SalesOrder";

    private final SalesOrderRepository orders;
    private final OutboxWriter outboxWriter;
    private final CreditCheckPort creditCheckPort;
    private final StockReservationPort reservationPort;
    private final TransactionTemplate transactions;
    private final OptimisticRetryExecutor retryExecutor;

    public OrderService(SalesOrderRepository orders, OutboxWriter outboxWriter, CreditCheckPort creditCheckPort,
                        StockReservationPort reservationPort, TransactionTemplate transactions,
                        OptimisticRetryExecutor retryExecutor) {
        this.orders = orders;
        this.outboxWriter = outboxWriter;
        this.creditCheckPort = creditCheckPort;
        this.reservationPort = reservationPort;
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
            boolean creditApproved = creditCheckPort.hasAvailableCredit(
                    tenantId, order.getPartnerId(), order.getTotal(), order.getCurrency());
            Map<UUID, UUID> reservationsByLine = new LinkedHashMap<>();
            if (creditApproved) {
                for (SalesOrderLine line : order.getLines()) {
                    if (line.getStatus() != LineStatus.OPEN) {
                        continue;
                    }
                    reservationPort.reserve(tenantId, line.getId(), line.getSkuId(), line.getQuantity())
                            .ifPresent(reservationId -> reservationsByLine.put(line.getId(), reservationId));
                }
            }
            order.confirm(creditApproved, request.backorderAuthorized(), reservationsByLine, actorId, request.reason());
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
            List<UUID> releasedReservations = order.cancel(actorId, request.reason());
            SalesOrder saved = orders.save(order);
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

    private SalesOrder load(UUID id) {
        return orders.findById(id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Orden no encontrada: " + id));
    }

    private static Map<String, Object> payload(SalesOrder order, String reason) {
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

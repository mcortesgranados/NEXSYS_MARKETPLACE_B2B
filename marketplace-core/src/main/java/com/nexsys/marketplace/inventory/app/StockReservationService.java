package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.inventory.domain.AvailabilityPromise;
import com.nexsys.marketplace.inventory.domain.AvailabilityPromiseRepository;
import com.nexsys.marketplace.inventory.domain.Backorder;
import com.nexsys.marketplace.inventory.domain.BackorderRepository;
import com.nexsys.marketplace.inventory.domain.StockItem;
import com.nexsys.marketplace.inventory.domain.StockItemRepository;
import com.nexsys.marketplace.inventory.domain.StockMovement;
import com.nexsys.marketplace.inventory.domain.StockMovementRepository;
import com.nexsys.marketplace.inventory.domain.StockReservation;
import com.nexsys.marketplace.inventory.domain.StockReservationRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Reserva condicional y no sobreventa (WF-20) mas el barrido de vencimiento y los backorders (WF-21).
 * {@code hold} recorre los nodos ACTIVE del SKU por prioridad y en cada uno ejecuta un unico
 * {@code UPDATE stock_item SET reserved = reserved + :qty ... WHERE on_hand - reserved - allocated -
 * safety_stock >= :qty} sin lectura previa: dos hilos por el ultimo ATP dejan exactamente a uno ganador.
 * {@code confirm} mueve reserved -> allocated; {@code release} es idempotente;
 * {@code expireDue} vence las HELD caducadas con {@code FOR UPDATE SKIP LOCKED} y emite
 * {@code InventoryReleased(reason=EXPIRED)}; los dos eventos van por el outbox.
 */
@Service
public class StockReservationService {

    private final StockItemRepository items;
    private final StockMovementRepository movements;
    private final StockReservationRepository reservations;
    private final AvailabilityPromiseRepository promises;
    private final BackorderRepository backorders;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public StockReservationService(StockItemRepository items, StockMovementRepository movements,
                                   StockReservationRepository reservations, AvailabilityPromiseRepository promises,
                                   BackorderRepository backorders, OutboxWriter outboxWriter, Clock clock) {
        this.items = items;
        this.movements = movements;
        this.reservations = reservations;
        this.promises = promises;
        this.backorders = backorders;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    /** Intenta reservar; vacio si ningun nodo tiene ATP (sin excepcion: lo decide Ordering). */
    @Transactional
    public Optional<StockReservation> hold(UUID orderId, UUID orderLineId, UUID skuId, int quantity, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad de la reserva debe ser positiva");
        }
        if (reservations.findByTenantIdAndOrderLineIdAndStatusIn(tenantId, orderLineId,
                List.of(StockReservation.Status.HELD, StockReservation.Status.CONFIRMED)).isPresent()) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe una reserva activa para la linea");
        }
        Instant now = clock.instant();
        for (UUID nodeId : items.candidateNodes(tenantId, skuId)) {
            if (items.tryReserve(tenantId, nodeId, skuId, quantity) == 1) {
                StockReservation reservation = reservations.save(StockReservation.held(tenantId, orderId, orderLineId,
                        skuId, nodeId, quantity, now));
                StockItem item = items.findByTenantIdAndNodeIdAndSkuId(tenantId, nodeId, skuId).orElseThrow();
                movements.save(StockMovement.of(tenantId, item.getId(), StockMovement.MovementType.RESERVE, 0,
                        "Reserva " + reservation.getId(), "ORDER_LINE", orderLineId, actorId, now));
                publish(tenantId, "InventoryReserved", reservation, null);
                return Optional.of(reservation);
            }
        }
        return Optional.empty();
    }

    /** Reserva estricta: sin ATP es {@code 409 INSUFFICIENT_ATP}. */
    @Transactional
    public StockReservation reserve(UUID orderId, UUID orderLineId, UUID skuId, int quantity, UUID actorId) {
        return hold(orderId, orderLineId, skuId, quantity, actorId)
                .orElseThrow(() -> new DomainException(ErrorCode.INSUFFICIENT_ATP,
                        "ATP insuficiente para reservar el SKU " + skuId));
    }

    /** Confirma: reserved -> allocated, on_hand igual. {@code CONFIRMED} es idempotente. */
    @Transactional
    public StockReservation confirm(UUID reservationId) {
        UUID tenantId = TenantContextHolder.require();
        StockReservation reservation = load(tenantId, reservationId);
        if (reservation.getStatus() == StockReservation.Status.CONFIRMED) {
            return reservation;
        }
        reservation.confirm();
        int moved = items.confirmReserved(tenantId, reservation.getNodeId(), reservation.getSkuId(),
                reservation.getQuantity());
        if (moved != 1) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La reserva no tiene reserved suficiente");
        }
        return reservations.save(reservation);
    }

    /** Libera (HELD o CONFIRMED); si ya estaba cerrada no hace nada. Emite {@code InventoryReleased}. */
    @Transactional
    public boolean release(UUID reservationId) {
        UUID tenantId = TenantContextHolder.require();
        StockReservation reservation = load(tenantId, reservationId);
        StockReservation.Status before = reservation.getStatus();
        if (!reservation.release()) {
            return false;
        }
        int released = before == StockReservation.Status.HELD
                ? items.releaseReserved(tenantId, reservation.getNodeId(), reservation.getSkuId(), reservation.getQuantity())
                : items.releaseAllocated(tenantId, reservation.getNodeId(), reservation.getSkuId(), reservation.getQuantity());
        if (released != 1) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El stock no tenia la cantidad reservada");
        }
        reservations.save(reservation);
        StockItem item = items.findByTenantIdAndNodeIdAndSkuId(tenantId, reservation.getNodeId(), reservation.getSkuId())
                .orElseThrow();
        movements.save(StockMovement.of(tenantId, item.getId(), StockMovement.MovementType.RELEASE, 0,
                "Liberacion " + reservation.getId(), "STOCK_RESERVATION", reservation.getId(), null, clock.instant()));
        publish(tenantId, "InventoryReleased", reservation, "RELEASED");
        return true;
    }

    /** Barrido (WF-21): vence las HELD con {@code expires_at < now} (lote con SKIP LOCKED) y libera una vez. */
    @Transactional
    public int expireDue(int limit) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        int expired = 0;
        for (StockReservation reservation : reservations.lockExpiredHeld(now, limit)) {
            if (!reservation.expire(now)) {
                continue;
            }
            int released = items.releaseReserved(tenantId, reservation.getNodeId(), reservation.getSkuId(),
                    reservation.getQuantity());
            if (released != 1) {
                throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El stock no tenia el reserved de la reserva");
            }
            reservations.save(reservation);
            StockItem item = items.findByTenantIdAndNodeIdAndSkuId(tenantId, reservation.getNodeId(),
                    reservation.getSkuId()).orElseThrow();
            movements.save(StockMovement.of(tenantId, item.getId(), StockMovement.MovementType.RELEASE, 0,
                    "EXPIRED", "STOCK_RESERVATION", reservation.getId(), null, now));
            publish(tenantId, "InventoryReleased", reservation, "EXPIRED");
            expired++;
        }
        return expired;
    }

    /** Backorder (WF-21): solo si una promesa observada del SKU tiene {@code backorder_allowed = true}. */
    @Transactional
    @Audited(action = "BackorderCreated", resourceType = "Backorder")
    public Backorder createBackorder(BackorderRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        boolean allowed = promises.findByTenantIdAndSkuId(tenantId, request.skuId()).stream()
                .anyMatch(AvailabilityPromise::isBackorderAllowed);
        if (!allowed) {
            throw new DomainException(ErrorCode.BACKORDER_NOT_ALLOWED,
                    "La disponibilidad observada del SKU no admite backorder");
        }
        if (backorders.findByTenantIdAndOrderLineIdAndStatus(tenantId, request.orderLineId(),
                Backorder.Status.OPEN).isPresent()) {
            throw new DomainException(ErrorCode.CONFLICT, "La linea ya tiene un backorder OPEN");
        }
        Backorder backorder = backorders.save(Backorder.open(tenantId, request.orderId(), request.orderLineId(),
                request.skuId(), request.quantity(), request.reason(), clock.instant()));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("backorderId", backorder.getId().toString());
        payload.put("orderId", backorder.getOrderId().toString());
        payload.put("orderLineId", backorder.getOrderLineId().toString());
        payload.put("skuId", backorder.getSkuId().toString());
        payload.put("quantity", backorder.getQuantity());
        outboxWriter.append(tenantId, "Backorder", backorder.getId(), "BackorderCreated", 1, payload);
        return backorder;
    }

    /**
     * Resuelve los backorders OPEN de una orden (WF-21): reserva y confirma cada linea que ya tiene ATP y
     * marca el backorder RESOLVED; la transicion BACKORDER -> ALLOCATED de la orden la hace Ordering (WF-28).
     */
    @Transactional
    public List<Backorder> resolveBackorders(UUID orderId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        List<Backorder> resolved = new java.util.ArrayList<>();
        for (Backorder backorder : backorders.findByTenantIdAndOrderIdAndStatus(tenantId, orderId,
                Backorder.Status.OPEN)) {
            Optional<StockReservation> held = hold(orderId, backorder.getOrderLineId(), backorder.getSkuId(),
                    backorder.getQuantity(), actorId);
            if (held.isPresent()) {
                confirm(held.get().getId());
                backorder.resolve(clock.instant());
                resolved.add(backorders.save(backorder));
            }
        }
        return resolved;
    }

    /** True si la reserva existe en el tenant y esta {@code CONFIRMED} (guarda de despacho, WF-38). */
    @Transactional(readOnly = true)
    public boolean isConfirmed(UUID reservationId) {
        UUID tenantId = TenantContextHolder.require();
        return reservations.findById(reservationId)
                .filter(found -> found.getTenantId().equals(tenantId))
                .map(found -> found.getStatus() == StockReservation.Status.CONFIRMED)
                .orElse(false);
    }

    /** Nodo sobre el que se reservo una linea (lo usa el RMA con reposicion para saber donde reponer). */
    @Transactional(readOnly = true)
    public Optional<UUID> nodeOf(UUID reservationId) {
        UUID tenantId = TenantContextHolder.require();
        return reservations.findById(reservationId)
                .filter(found -> found.getTenantId().equals(tenantId))
                .map(StockReservation::getNodeId);
    }

    /**
     * Despacho (WF-38): una reserva {@code CONFIRMED} sale del almacen. {@code on_hand} y
     * {@code allocated} bajan por {@code quantity} en un unico {@code UPDATE} condicional y se deja
     * un {@code StockMovement OUT} negativo (el libro sigue cuadrando con {@code on_hand}). La reserva
     * no cambia de estado: su cantidad ya no esta ni reservada ni asignada.
     */
    @Transactional
    public void consume(UUID reservationId, int quantity, String referenceType, UUID referenceId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad despachada debe ser positiva");
        }
        StockReservation reservation = load(tenantId, reservationId);
        if (reservation.getStatus() != StockReservation.Status.CONFIRMED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo se despacha una reserva CONFIRMED (actual " + reservation.getStatus() + ")");
        }
        int moved = items.consumeAllocated(tenantId, reservation.getNodeId(), reservation.getSkuId(), quantity);
        if (moved != 1) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "El stock no tiene allocated suficiente para despachar la reserva");
        }
        StockItem item = items.findByTenantIdAndNodeIdAndSkuId(tenantId, reservation.getNodeId(),
                reservation.getSkuId()).orElseThrow();
        movements.save(StockMovement.of(tenantId, item.getId(), StockMovement.MovementType.OUT, -quantity,
                "Despacho de la reserva " + reservation.getId(), referenceType, referenceId, actorId,
                clock.instant()));
    }

    private StockReservation load(UUID tenantId, UUID reservationId) {
        return reservations.findById(reservationId)
                .filter(found -> found.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Reserva no encontrada"));
    }

    private void publish(UUID tenantId, String eventType, StockReservation reservation, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reservationId", reservation.getId().toString());
        payload.put("orderLineId", reservation.getOrderLineId().toString());
        payload.put("skuId", reservation.getSkuId().toString());
        payload.put("nodeId", reservation.getNodeId().toString());
        payload.put("quantity", reservation.getQuantity());
        payload.put("status", reservation.getStatus().name());
        if (reason != null) {
            payload.put("reason", reason);
        }
        outboxWriter.append(tenantId, "StockReservation", reservation.getId(), eventType, 1, payload);
    }
}

package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.InventoryLogisticsPort;
import com.nexsys.marketplace.logistics.domain.OrderFulfillmentPort;
import com.nexsys.marketplace.logistics.domain.OrderFulfillmentPort.LineSnapshot;
import com.nexsys.marketplace.logistics.domain.Serial;
import com.nexsys.marketplace.logistics.domain.SerialRepository;
import com.nexsys.marketplace.logistics.domain.Shipment;
import com.nexsys.marketplace.logistics.domain.ShipmentLine;
import com.nexsys.marketplace.logistics.domain.ShipmentRepository;
import com.nexsys.marketplace.logistics.domain.ShipmentStatus;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Casos de uso del envio (WF-38, SM-06).
 *
 * <p>Guardas de negocio, no CRUD de tracking:</p>
 * <ul>
 *   <li>{@code create}: la orden debe estar {@code ALLOCATED}/{@code PARTIALLY_FULFILLED}; las lineas
 *       pertenecen a la orden, la cantidad no excede lo pedido menos lo ya entregado o comprometido en
 *       otros envios vivos, y cada serial existe, es del SKU de la linea y no viaja en otro envio activo
 *       (indice unico parcial de {@code serial.active_shipment_id} → {@code 409 CONFLICT}).</li>
 *   <li>{@code pick}: confirma la reserva de cada linea ({@code HELD -> CONFIRMED}); si la reserva no es
 *       confirmable (liberada, vencida o inexistente) responde {@code 409 ILLEGAL_STATE_TRANSITION}.</li>
 *   <li>{@code ship}: re-verifica que la reserva siga {@code CONFIRMED}, que cada linea tenga serial
 *       ({@code 409 SERIAL_NOT_ASSIGNED}), pasa los seriales a {@code IN_TRANSIT}, consume el stock
 *       asignado ({@code on_hand}/{@code allocated} bajan y queda el movimiento {@code OUT}) y emite
 *       {@code ShipmentDispatched} en el outbox.</li>
 *   <li>{@code deliver}: exige POD (receptor y fecha), pasa los seriales a {@code DELIVERED} (los libera
 *       del envio activo) y emite {@code ShipmentDelivered}; la orden la actualiza el consumidor de
 *       inbox {@code ordering.shipment-delivered}.</li>
 * </ul>
 */
@Service
public class ShipmentService {

    static final String AGGREGATE_TYPE = "Shipment";
    static final int EVENT_VERSION = 1;
    private static final Set<String> SHIPPABLE_ORDER_STATUSES = Set.of("ALLOCATED", "PARTIALLY_FULFILLED");

    private final ShipmentRepository shipments;
    private final SerialRepository serials;
    private final OrderFulfillmentPort orders;
    private final InventoryLogisticsPort inventory;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public ShipmentService(ShipmentRepository shipments, SerialRepository serials, OrderFulfillmentPort orders,
                           InventoryLogisticsPort inventory, OutboxWriter outboxWriter, Clock clock) {
        this.shipments = shipments;
        this.serials = serials;
        this.orders = orders;
        this.inventory = inventory;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "ShipmentCreated", resourceType = "Shipment")
    public ShipmentResponse create(CreateShipmentRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        OrderFulfillmentPort.OrderSnapshot order = orders.findOrder(request.orderId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                        "Orden no encontrada: " + request.orderId()));
        if (!SHIPPABLE_ORDER_STATUSES.contains(order.status())) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden ALLOCATED o PARTIALLY_FULFILLED puede enviarse; estado actual: " + order.status());
        }
        Shipment shipment = Shipment.created(tenantId, order.id(), request.carrier(), request.trackingNumber(), now);
        Set<UUID> seenSerials = new HashSet<>();
        Map<UUID, Integer> requestedByLine = new LinkedHashMap<>();
        for (ShipmentLineRequest lineRequest : request.lines()) {
            LineSnapshot orderLine = order.line(lineRequest.orderLineId())
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "La linea " + lineRequest.orderLineId() + " no pertenece a la orden"));
            for (UUID serialId : lineRequest.serialIds()) {
                if (!seenSerials.add(serialId)) {
                    throw new DomainException(ErrorCode.VALIDATION_FAILED,
                            "El serial " + serialId + " esta repetido en el envio");
                }
                shipment.addLine(orderLine.id(), 1, serialId);
            }
            requestedByLine.merge(orderLine.id(), lineRequest.serialIds().size(), Integer::sum);
        }
        Map<UUID, Integer> committed = committedByLine(order.id());
        for (Map.Entry<UUID, Integer> entry : requestedByLine.entrySet()) {
            LineSnapshot orderLine = order.line(entry.getKey()).orElseThrow();
            int pending = orderLine.quantity() - orderLine.deliveredQuantity()
                    - committed.getOrDefault(entry.getKey(), 0);
            if (entry.getValue() > pending) {
                throw new DomainException(ErrorCode.CONFLICT,
                        "El envio excede lo pendiente de la linea " + entry.getKey() + ": pendiente " + pending
                                + ", solicitado " + entry.getValue());
            }
        }
        List<Serial> touched = new ArrayList<>();
        for (ShipmentLine line : shipment.getLines()) {
            Serial serial = serials.findById(line.getSerialId())
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Serial no encontrado: " + line.getSerialId()));
            LineSnapshot orderLine = order.line(line.getOrderLineId()).orElseThrow();
            if (!serial.getSkuId().equals(orderLine.skuId())) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "El serial " + serial.getSerialNumber() + " no es del SKU de la linea");
            }
            serial.assignTo(shipment.getId(), now);
            touched.add(serial);
        }
        try {
            Shipment saved = shipments.saveAndFlush(shipment);
            serials.saveAllAndFlush(touched);
            return ShipmentResponse.from(saved);
        } catch (DataIntegrityViolationException clash) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Un serial ya esta asignado a otro envio activo o la linea del envio esta repetida");
        }
    }

    /** {@code CREATED -> PICKING}: confirma las reservas de las lineas del envio. */
    @Transactional
    @Audited(action = "ShipmentPicked", resourceType = "Shipment")
    public ShipmentResponse pick(UUID id, UUID actorId) {
        Instant now = clock.instant();
        Shipment shipment = load(id);
        OrderFulfillmentPort.OrderSnapshot order = requireOrder(shipment.getOrderId());
        shipment.pick(now);
        Map<UUID, Integer> byLine = quantitiesByOrderLine(shipment);
        for (UUID orderLineId : byLine.keySet()) {
            LineSnapshot orderLine = order.line(orderLineId)
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Linea de orden no encontrada: " + orderLineId));
            if (orderLine.reservationId() == null) {
                throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                        "La linea " + orderLineId + " no tiene reserva confirmada para preparar el envio");
            }
        }
        Shipment saved = shipments.saveAndFlush(shipment);
        // La respuesta se arma antes de tocar inventario: el UPDATE condicional de la reserva limpia el
        // contexto de persistencia y dejaria el envio (y su tracking) fuera de la sesion.
        ShipmentResponse response = ShipmentResponse.from(saved);
        for (UUID orderLineId : byLine.keySet()) {
            LineSnapshot orderLine = order.line(orderLineId).orElseThrow();
            inventory.confirmReservation(orderLine.reservationId());
        }
        return response;
    }

    /** {@code PICKING -> SHIPPED}: reserva confirmada, seriales asignados, stock consumido y evento. */
    @Transactional
    @Audited(action = "ShipmentDispatched", resourceType = "Shipment")
    public ShipmentResponse ship(UUID id, UUID actorId) {
        Instant now = clock.instant();
        Shipment shipment = load(id);
        OrderFulfillmentPort.OrderSnapshot order = requireOrder(shipment.getOrderId());
        Map<UUID, Integer> byLine = quantitiesByOrderLine(shipment);
        for (UUID orderLineId : byLine.keySet()) {
            LineSnapshot orderLine = order.line(orderLineId).orElseThrow();
            if (orderLine.reservationId() == null || !inventory.isReservationConfirmed(orderLine.reservationId())) {
                throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                        "La reserva de la linea " + orderLineId + " no esta CONFIRMED; no se puede despachar");
            }
        }
        shipment.ship(now);
        List<Serial> touched = new ArrayList<>();
        for (ShipmentLine line : shipment.getLines()) {
            Serial serial = serials.findById(line.getSerialId())
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Serial no encontrado: " + line.getSerialId()));
            serial.markInTransit(now);
            touched.add(serial);
        }
        Shipment saved;
        try {
            serials.saveAllAndFlush(touched);
            saved = shipments.saveAndFlush(shipment);
        } catch (DataIntegrityViolationException clash) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Un serial ya esta asignado a otro envio activo");
        }
        // Respuesta y evento se arman antes de consumir stock: el UPDATE condicional de allocated
        // limpia el contexto de persistencia.
        ShipmentResponse response = ShipmentResponse.from(saved);
        Map<String, Object> eventPayload = payload(saved);
        for (Map.Entry<UUID, Integer> entry : byLine.entrySet()) {
            LineSnapshot orderLine = order.line(entry.getKey()).orElseThrow();
            inventory.consumeReservation(orderLine.reservationId(), entry.getValue(), "SHIPMENT", saved.getId(),
                    actorId);
        }
        outboxWriter.append(saved.getTenantId(), AGGREGATE_TYPE, saved.getId(), "ShipmentDispatched",
                EVENT_VERSION, eventPayload);
        return response;
    }

    /** {@code SHIPPED -> IN_TRANSIT}: el transportista reporta el envio en ruta. */
    @Transactional
    @Audited(action = "ShipmentInTransit", resourceType = "Shipment")
    public ShipmentResponse markInTransit(UUID id, String description, UUID actorId) {
        Shipment shipment = load(id);
        shipment.markInTransit(clock.instant(), description);
        return ShipmentResponse.from(shipments.save(shipment));
    }

    /**
     * {@code IN_TRANSIT -> DELIVERED}: exige POD (receptor y fecha), entrega los seriales y emite
     * {@code ShipmentDelivered} con las lineas entregadas para que Ordering actualice la orden.
     */
    @Transactional
    @Audited(action = "ShipmentDelivered", resourceType = "Shipment")
    public ShipmentResponse deliver(UUID id, DeliverShipmentRequest request, UUID actorId) {
        Instant now = clock.instant();
        Shipment shipment = load(id);
        Instant deliveredAt = request.deliveredAt() == null ? now : request.deliveredAt();
        shipment.deliver(request.receivedBy(), request.documentUrl(), deliveredAt, now);
        List<Serial> touched = new ArrayList<>();
        for (ShipmentLine line : shipment.getLines()) {
            if (line.getSerialId() == null) {
                continue;
            }
            Serial serial = serials.findById(line.getSerialId())
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Serial no encontrado: " + line.getSerialId()));
            serial.markDelivered(now);
            touched.add(serial);
        }
        if (!touched.isEmpty()) {
            serials.saveAllAndFlush(touched);
        }
        Shipment saved = shipments.save(shipment);
        outboxWriter.append(saved.getTenantId(), AGGREGATE_TYPE, saved.getId(), "ShipmentDelivered",
                EVENT_VERSION, payload(saved));
        return ShipmentResponse.from(saved);
    }

    /** {@code CREATED | PICKING -> CANCELLED}: libera los seriales asignados del envio activo. */
    @Transactional
    @Audited(action = "ShipmentCancelled", resourceType = "Shipment")
    public ShipmentResponse cancel(UUID id, String reason, UUID actorId) {
        Instant now = clock.instant();
        Shipment shipment = load(id);
        shipment.cancel(now, reason);
        List<Serial> touched = new ArrayList<>();
        for (ShipmentLine line : shipment.getLines()) {
            if (line.getSerialId() == null) {
                continue;
            }
            serials.findById(line.getSerialId()).ifPresent(serial -> {
                serial.releaseFromShipment(now);
                touched.add(serial);
            });
        }
        Shipment saved = shipments.save(shipment);
        if (!touched.isEmpty()) {
            serials.saveAllAndFlush(touched);
        }
        return ShipmentResponse.from(saved);
    }

    /** {@code SHIPPED | IN_TRANSIT -> FAILED}: novedad de entrega; el stock ya salio. */
    @Transactional
    @Audited(action = "ShipmentFailed", resourceType = "Shipment")
    public ShipmentResponse fail(UUID id, String reason, UUID actorId) {
        Shipment shipment = load(id);
        shipment.fail(clock.instant(), reason);
        return ShipmentResponse.from(shipments.save(shipment));
    }

    /** {@code FAILED -> IN_TRANSIT}: reintento de entrega. */
    @Transactional
    @Audited(action = "ShipmentRetried", resourceType = "Shipment")
    public ShipmentResponse retry(UUID id, UUID actorId) {
        Shipment shipment = load(id);
        shipment.retry(clock.instant());
        return ShipmentResponse.from(shipments.save(shipment));
    }

    @Transactional(readOnly = true)
    public ShipmentResponse get(UUID id) {
        return ShipmentResponse.from(load(id));
    }

    @Transactional(readOnly = true)
    public List<ShipmentSummaryResponse> list(UUID orderId) {
        List<Shipment> found = orderId == null
                ? shipments.findByTenantIdOrderByCreatedAtDesc(TenantContextHolder.require())
                : shipments.findByOrderId(orderId);
        return found.stream().map(ShipmentSummaryResponse::from).toList();
    }

    private Shipment load(UUID id) {
        return shipments.findById(id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Envio no encontrado: " + id));
    }

    private OrderFulfillmentPort.OrderSnapshot requireOrder(UUID orderId) {
        return orders.findOrder(orderId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Orden no encontrada: " + orderId));
    }

    /**
     * Cantidad comprometida por linea en envios aun en curso (ni cancelados, ni devueltos, ni ya
     * entregados: lo entregado se descuenta por {@code delivered_quantity} de la linea).
     */
    private Map<UUID, Integer> committedByLine(UUID orderId) {
        Map<UUID, Integer> committed = new HashMap<>();
        for (Shipment existing : shipments.findByOrderId(orderId)) {
            ShipmentStatus status = existing.getStatus();
            if (status == ShipmentStatus.CANCELLED || status == ShipmentStatus.RETURNED
                    || status == ShipmentStatus.DELIVERED) {
                continue;
            }
            for (ShipmentLine line : existing.getLines()) {
                committed.merge(line.getOrderLineId(), line.getQuantity(), Integer::sum);
            }
        }
        return committed;
    }

    /** Cantidad del envio agrupada por linea de orden (un serial por linea de envio). */
    private static Map<UUID, Integer> quantitiesByOrderLine(Shipment shipment) {
        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        for (ShipmentLine line : shipment.getLines()) {
            quantities.merge(line.getOrderLineId(), line.getQuantity(), Integer::sum);
        }
        return quantities;
    }

    private static Map<String, Object> payload(Shipment shipment) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("shipmentId", shipment.getId().toString());
        payload.put("orderId", shipment.getOrderId().toString());
        payload.put("carrier", shipment.getCarrier());
        payload.put("trackingNumber", shipment.getTrackingNumber());
        payload.put("status", shipment.getStatus().name());
        List<Map<String, Object>> lines = new ArrayList<>();
        for (ShipmentLine line : shipment.getLines()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("orderLineId", line.getOrderLineId().toString());
            item.put("quantity", line.getQuantity());
            item.put("serialId", line.getSerialId() == null ? null : line.getSerialId().toString());
            lines.add(item);
        }
        payload.put("lines", lines);
        if (shipment.getShippedAt() != null) {
            payload.put("shippedAt", shipment.getShippedAt().toString());
        }
        if (shipment.getDeliveredAt() != null) {
            payload.put("deliveredAt", shipment.getDeliveredAt().toString());
        }
        return payload;
    }
}

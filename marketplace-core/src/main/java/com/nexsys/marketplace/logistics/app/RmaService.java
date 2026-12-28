package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.CreditNotePort;
import com.nexsys.marketplace.logistics.domain.CreditNotePort.CreditNoteRef;
import com.nexsys.marketplace.logistics.domain.InventoryLogisticsPort;
import com.nexsys.marketplace.logistics.domain.OrderFulfillmentPort;
import com.nexsys.marketplace.logistics.domain.OrderFulfillmentPort.LineSnapshot;
import com.nexsys.marketplace.logistics.domain.Rma;
import com.nexsys.marketplace.logistics.domain.RmaRepository;
import com.nexsys.marketplace.logistics.domain.RmaResolution;
import com.nexsys.marketplace.logistics.domain.RmaStatus;
import com.nexsys.marketplace.logistics.domain.Serial;
import com.nexsys.marketplace.logistics.domain.SerialRepository;
import com.nexsys.marketplace.logistics.domain.SerialStatus;
import com.nexsys.marketplace.logistics.domain.Shipment;
import com.nexsys.marketplace.logistics.domain.ShipmentRepository;
import com.nexsys.marketplace.logistics.domain.ShipmentStatus;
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
import java.util.UUID;

/**
 * Casos de uso del RMA y las compensaciones logisticas (WF-39).
 *
 * <ul>
 *   <li>{@code create}: solo sobre cantidad ya entregada y no devuelta antes; el serial, si viene, debe
 *       estar {@code DELIVERED} y ser del SKU de la linea; el importe a acreditar y el nodo de
 *       reposicion se fijan al crear.</li>
 *   <li>{@code receive RESTOCK}: repone stock con un movimiento {@code RETURN} en el nodo del RMA, deja
 *       el serial {@code RETURNED} y cierra el RMA ({@code CLOSED}).</li>
 *   <li>{@code receive SCRAP}: no repone; emite la nota credito sobre la factura activa de la orden por
 *       {@code creditAmount} ({@code CreditNotePort}), da de baja el serial y deja el RMA
 *       {@code CREDITED}. Si la orden no tiene factura activa responde 409.</li>
 *   <li>Cuando el RMA devolvio todo lo entregado de la orden, la orden pasa a {@code RETURNED} y sus
 *       envios {@code DELIVERED} pasan a {@code RETURNED}.</li>
 * </ul>
 *
 * <p>Un segundo {@code receive} sobre el mismo RMA responde {@code 409 ILLEGAL_STATE_TRANSITION} (ya no
 * esta {@code APPROVED}) y no repone dos veces; en HTTP el endpoint ademas es {@code @Idempotent}.</p>
 */
@Service
public class RmaService {

    static final String AGGREGATE_TYPE = "Rma";
    static final int EVENT_VERSION = 1;

    private final RmaRepository rmas;
    private final SerialRepository serials;
    private final ShipmentRepository shipments;
    private final OrderFulfillmentPort orders;
    private final InventoryLogisticsPort inventory;
    private final CreditNotePort billing;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public RmaService(RmaRepository rmas, SerialRepository serials, ShipmentRepository shipments,
                      OrderFulfillmentPort orders, InventoryLogisticsPort inventory, CreditNotePort billing,
                      OutboxWriter outboxWriter, Clock clock) {
        this.rmas = rmas;
        this.serials = serials;
        this.shipments = shipments;
        this.orders = orders;
        this.inventory = inventory;
        this.billing = billing;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "RmaRequested", resourceType = "Rma")
    public RmaResponse create(CreateRmaRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        OrderFulfillmentPort.OrderSnapshot order = orders.findOrderByLineId(request.orderLineId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                        "Linea de orden no encontrada: " + request.orderLineId()));
        LineSnapshot line = order.line(request.orderLineId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                        "Linea no encontrada en la orden: " + request.orderLineId()));
        if (line.deliveredQuantity() <= 0) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "La linea " + line.id() + " no tiene unidades entregadas; no se puede abrir un RMA");
        }
        int alreadyRequested = 0;
        for (Rma existing : rmas.findByOrderId(order.id())) {
            if (existing.getOrderLineId().equals(line.id()) && existing.getStatus() != RmaStatus.REJECTED) {
                alreadyRequested += existing.getQuantity();
            }
        }
        if (request.quantity() > line.deliveredQuantity() - alreadyRequested) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "El RMA excede lo entregado y no devuelto de la linea: entregado " + line.deliveredQuantity()
                            + ", en RMA " + alreadyRequested + ", solicitado " + request.quantity());
        }
        if (request.serialId() != null) {
            Serial serial = serials.findById(request.serialId())
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Serial no encontrado: " + request.serialId()));
            if (!serial.getSkuId().equals(line.skuId())) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "El serial " + serial.getSerialNumber() + " no es del SKU de la linea");
            }
            if (serial.getStatus() != SerialStatus.DELIVERED) {
                throw new DomainException(ErrorCode.CONFLICT,
                        "El serial " + serial.getSerialNumber() + " no esta entregado (estado "
                                + serial.getStatus() + ")");
            }
            if (request.quantity() > 1) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "Un RMA con serial es de una unidad");
            }
        }
        UUID stockNodeId = request.stockNodeId();
        if (stockNodeId == null && line.reservationId() != null) {
            stockNodeId = inventory.reservationNodeId(line.reservationId()).orElse(null);
        }
        Rma rma = Rma.requested(tenantId, order.id(), line.id(), line.skuId(), request.serialId(),
                request.quantity(), request.reason(), stockNodeId, request.creditAmount(), clock.instant());
        Rma saved = rmas.save(rma);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "RmaRequested", EVENT_VERSION, payload(saved));
        return RmaResponse.from(saved);
    }

    @Transactional
    @Audited(action = "RmaApproved", resourceType = "Rma")
    public RmaResponse approve(UUID id, UUID actorId) {
        Rma rma = load(id);
        rma.approve(clock.instant());
        return RmaResponse.from(rmas.save(rma));
    }

    @Transactional
    @Audited(action = "RmaRejected", resourceType = "Rma")
    public RmaResponse reject(UUID id, UUID actorId) {
        Rma rma = load(id);
        rma.reject(clock.instant());
        return RmaResponse.from(rmas.save(rma));
    }

    /**
     * Recepcion de la mercancia (WF-39): repone stock ({@code RESTOCK}) o acredita con nota credito
     * ({@code SCRAP}); en ambos casos cierra el RMA y evalua si la orden queda {@code RETURNED}.
     */
    @Transactional
    @Audited(action = "RmaReceived", resourceType = "Rma")
    public RmaResponse receive(UUID id, ReceiveRmaRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Rma rma = load(id);
        if (request == null || request.resolution() == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El RMA exige una resolucion (RESTOCK o SCRAP)");
        }
        if (request.resolution() == RmaResolution.RESTOCK) {
            if (rma.getStockNodeId() == null) {
                throw new DomainException(ErrorCode.CONFLICT,
                        "El RMA no tiene nodo de stock para reponer; indica stockNodeId al crearlo");
            }
            rma.receive(RmaResolution.RESTOCK, now);
            inventory.returnStock(rma.getStockNodeId(), rma.getSkuId(), rma.getQuantity(),
                    "RMA " + rma.getId() + ": " + rma.getReason(), "RMA", rma.getId(), actorId);
            if (rma.getSerialId() != null) {
                Serial serial = serials.findById(rma.getSerialId()).orElseThrow();
                serial.markReturnedToStock(rma.getStockNodeId(), now);
                serials.save(serial);
            }
        } else {
            if (rma.getCreditAmount().signum() <= 0) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "Un RMA sin reposicion exige importe de nota credito (creditAmount > 0)");
            }
            rma.receive(RmaResolution.SCRAP, now);
            CreditNoteRef note = billing.creditOrder(rma.getOrderId(), rma.getCreditAmount(),
                    "RMA " + rma.getId() + ": " + rma.getReason(), actorId)
                    .orElseThrow(() -> new DomainException(ErrorCode.CONFLICT,
                            "La orden no tiene una factura activa para acreditar el RMA"));
            rma.credit(note.creditNoteId(), rma.getCreditAmount(), now);
            if (rma.getSerialId() != null) {
                Serial serial = serials.findById(rma.getSerialId()).orElseThrow();
                serial.markScrapped(now);
                serials.save(serial);
            }
        }
        Rma saved = rmas.save(rma);
        OrderFulfillmentPort.OrderSnapshot order = orders.findOrder(saved.getOrderId()).orElseThrow();
        int returned = 0;
        for (Rma other : rmas.findByOrderId(saved.getOrderId())) {
            if (other.getStatus() == RmaStatus.RECEIVED || other.getStatus() == RmaStatus.CREDITED
                    || other.getStatus() == RmaStatus.CLOSED) {
                returned += other.getQuantity();
            }
        }
        if (order.deliveredTotal() > 0 && returned >= order.deliveredTotal()) {
            orders.markReturned(order.id(), actorId, "RMA " + saved.getId() + " devolvio todo lo entregado");
            for (Shipment shipment : shipments.findByOrderId(order.id())) {
                if (shipment.getStatus() == ShipmentStatus.DELIVERED) {
                    shipment.markReturned(now, "Devolucion total por RMA " + saved.getId());
                    shipments.save(shipment);
                }
            }
        }
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "RmaCompleted", EVENT_VERSION, payload(saved));
        return RmaResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public RmaResponse get(UUID id) {
        return RmaResponse.from(load(id));
    }

    @Transactional(readOnly = true)
    public List<RmaSummaryResponse> list(UUID orderId, RmaStatus status) {
        List<Rma> found = orderId == null
                ? rmas.findByTenantIdOrderByCreatedAtDesc(TenantContextHolder.require())
                : rmas.findByOrderId(orderId);
        return found.stream()
                .filter(rma -> status == null || rma.getStatus() == status)
                .map(RmaSummaryResponse::from)
                .toList();
    }

    private Rma load(UUID id) {
        return rmas.findById(id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "RMA no encontrado: " + id));
    }

    private static Map<String, Object> payload(Rma rma) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rmaId", rma.getId().toString());
        payload.put("orderId", rma.getOrderId().toString());
        payload.put("orderLineId", rma.getOrderLineId().toString());
        payload.put("skuId", rma.getSkuId().toString());
        payload.put("serialId", rma.getSerialId() == null ? null : rma.getSerialId().toString());
        payload.put("quantity", rma.getQuantity());
        payload.put("reason", rma.getReason());
        payload.put("status", rma.getStatus().name());
        payload.put("resolution", rma.getResolution() == null ? null : rma.getResolution().name());
        payload.put("creditAmount", rma.getCreditAmount());
        payload.put("creditNoteId", rma.getCreditNoteId() == null ? null : rma.getCreditNoteId().toString());
        return payload;
    }
}

package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.inventory.domain.AvailabilityPromise;
import com.nexsys.marketplace.inventory.domain.AvailabilityPromiseRepository;
import com.nexsys.marketplace.inventory.domain.InventoryNode;
import com.nexsys.marketplace.inventory.domain.InventoryNodeRepository;
import com.nexsys.marketplace.inventory.domain.StockItem;
import com.nexsys.marketplace.inventory.domain.StockItemRepository;
import com.nexsys.marketplace.inventory.domain.StockMovement;
import com.nexsys.marketplace.inventory.domain.StockMovementRepository;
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
import java.util.Map;
import java.util.UUID;

/**
 * Inventario (WF-19): nodos, entradas, salidas, ajustes y observaciones de disponibilidad. Todo cambio
 * de {@code on_hand} deja exactamente un {@link StockMovement} (libro: {@code sum(quantity) == on_hand});
 * un ajuste negativo exige motivo y cualquier movimiento que deje {@code on_hand < reserved + allocated +
 * safety_stock} es {@code 409 INSUFFICIENT_STOCK}. Tambien concilia (WF-21) inyectando un ADJUST cuando
 * {@code on_hand} no coincide con la suma de movimientos.
 */
@Service
public class InventoryService {

    private final InventoryNodeRepository nodes;
    private final StockItemRepository items;
    private final StockMovementRepository movements;
    private final AvailabilityPromiseRepository promises;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public InventoryService(InventoryNodeRepository nodes, StockItemRepository items, StockMovementRepository movements,
                            AvailabilityPromiseRepository promises, OutboxWriter outboxWriter, Clock clock) {
        this.nodes = nodes;
        this.items = items;
        this.movements = movements;
        this.promises = promises;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "InventoryNodeRegistered", resourceType = "InventoryNode")
    public InventoryNode registerNode(RegisterNodeRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        if (nodes.findByTenantIdAndCode(tenantId, request.code().trim().toUpperCase()).isPresent()) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un nodo con el codigo " + request.code());
        }
        return nodes.save(InventoryNode.create(tenantId, request.code(), request.name(), request.type(),
                request.country(), request.priority()));
    }

    @Transactional
    @Audited(action = "StockReceived", resourceType = "StockItem")
    public StockItem receive(StockMovementRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        InventoryNode node = requireActiveNode(tenantId, request.nodeId());
        StockItem item = items.findByTenantIdAndNodeIdAndSkuId(tenantId, node.getId(), request.skuId())
                .orElseGet(() -> StockItem.create(tenantId, node.getId(), request.skuId(), 0));
        item.receive(request.quantity());
        StockItem saved = items.save(item);
        movements.save(StockMovement.of(tenantId, saved.getId(), StockMovement.MovementType.IN, request.quantity(),
                request.reason(), request.referenceType(), request.referenceId(), actorId, clock.instant()));
        return saved;
    }

    /**
     * Reposicion por RMA (WF-39): suma {@code quantity} a {@code on_hand} del nodo y SKU y deja un
     * {@code StockMovement RETURN} positivo, de modo que {@code sum(quantity) == on_hand} sigue
     * cuadrando. El nodo debe estar ACTIVE.
     */
    @Transactional
    @Audited(action = "StockReturned", resourceType = "StockItem")
    public StockItem receiveReturn(UUID nodeId, UUID skuId, int quantity, String reason, String referenceType,
                                   UUID referenceId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad devuelta debe ser positiva");
        }
        InventoryNode node = requireActiveNode(tenantId, nodeId);
        StockItem item = items.findByTenantIdAndNodeIdAndSkuId(tenantId, node.getId(), skuId)
                .orElseGet(() -> StockItem.create(tenantId, node.getId(), skuId, 0));
        item.receive(quantity);
        StockItem saved = items.save(item);
        movements.save(StockMovement.of(tenantId, saved.getId(), StockMovement.MovementType.RETURN, quantity,
                reason, referenceType, referenceId, actorId, clock.instant()));
        return saved;
    }

    @Transactional
    @Audited(action = "StockOutbound", resourceType = "StockItem")
    public StockItem outbound(StockMovementRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        StockItem item = requireItem(tenantId, request.nodeId(), request.skuId());
        item.outbound(request.quantity());
        StockItem saved = items.save(item);
        movements.save(StockMovement.of(tenantId, saved.getId(), StockMovement.MovementType.OUT, -request.quantity(),
                request.reason(), request.referenceType(), request.referenceId(), actorId, clock.instant()));
        return saved;
    }

    @Transactional
    @Audited(action = "StockAdjusted", resourceType = "StockItem")
    public StockItem adjust(AdjustStockRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        StockItem item = requireItem(tenantId, request.nodeId(), request.skuId());
        item.adjust(request.delta(), request.reason());
        StockItem saved = items.save(item);
        movements.save(StockMovement.of(tenantId, saved.getId(), StockMovement.MovementType.ADJUST, request.delta(),
                request.reason(), request.referenceType(), request.referenceId(), actorId, clock.instant()));
        return saved;
    }

    @Transactional(readOnly = true)
    public StockItem getStock(UUID nodeId, UUID skuId) {
        UUID tenantId = TenantContextHolder.require();
        return requireItem(tenantId, nodeId, skuId);
    }

    @Transactional
    @Audited(action = "AvailabilityObserved", resourceType = "AvailabilityPromise")
    public AvailabilityPromise observe(ObservePromiseRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        InventoryNode node = requireActiveNode(tenantId, request.nodeId());
        Instant now = clock.instant();
        AvailabilityPromise promise = promises.findByTenantIdAndSkuIdAndNodeId(tenantId, request.skuId(), node.getId())
                .map(existing -> {
                    existing.reobserve(request.atp(), request.leadTimeDays(), request.backorderAllowed(),
                            request.source(), now);
                    return existing;
                })
                .orElseGet(() -> AvailabilityPromise.observe(tenantId, request.skuId(), node.getId(), request.atp(),
                        request.leadTimeDays(), request.backorderAllowed(), request.source(), now));
        return promises.save(promise);
    }

    /**
     * Conciliacion (WF-21): si {@code on_hand} no coincide con la suma de movimientos del item, aplica un
     * ADJUST por la diferencia con motivo RECONCILIATION y publica {@code ReconciliationMismatch}.
     */
    @Transactional
    public int reconcile(UUID tenantId) {
        int mismatches = 0;
        for (StockItem item : items.findByTenantId(tenantId)) {
            long expected = movements.sumOnHandDelta(tenantId, item.getId());
            int diff = (int) (expected - item.getOnHand());
            if (diff == 0) {
                continue;
            }
            int before = item.getOnHand();
            item.adjust(diff, "RECONCILIATION");
            StockItem saved = items.save(item);
            movements.save(StockMovement.of(tenantId, saved.getId(), StockMovement.MovementType.ADJUST, diff,
                    "RECONCILIATION", "RECONCILIATION", saved.getId(), null, clock.instant()));
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("stockItemId", saved.getId().toString());
            payload.put("skuId", saved.getSkuId().toString());
            payload.put("expectedOnHand", expected);
            payload.put("observedOnHand", before);
            payload.put("adjustment", diff);
            outboxWriter.append(tenantId, "StockItem", saved.getId(), "ReconciliationMismatch", 1, payload);
            mismatches++;
        }
        return mismatches;
    }

    private InventoryNode requireActiveNode(UUID tenantId, UUID nodeId) {
        InventoryNode node = nodes.findById(nodeId)
                .filter(found -> found.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Nodo de inventario no encontrado"));
        if (node.getStatus() != InventoryNode.NodeStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El nodo de inventario esta INACTIVE");
        }
        return node;
    }

    private StockItem requireItem(UUID tenantId, UUID nodeId, UUID skuId) {
        return items.findByTenantIdAndNodeIdAndSkuId(tenantId, nodeId, skuId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Stock no encontrado para el nodo y SKU"));
    }
}

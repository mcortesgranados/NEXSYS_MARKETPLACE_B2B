package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.PurchaseOrder;
import com.nexsys.marketplace.ordering.domain.PurchaseOrderLine;
import com.nexsys.marketplace.ordering.domain.PurchaseOrderRepository;
import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderLine;
import com.nexsys.marketplace.ordering.domain.SupplierSourcingPort;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Ordenes de compra (WF-28).
 *
 * <p>{@link #issueSupplierOrders} agrupa las lineas de una orden de venta por proveedor (el que ofrece
 * cada SKU en {@code supplier_product}, tomado de la fachada de red), crea una PO {@code SUPPLIER} en
 * {@code DRAFT} por proveedor con {@code po_number} unico por tenant y emite {@code PurchaseOrderIssued}.
 * Si el proveedor no esta activo responde {@code 409 SUPPLIER_INACTIVE} sin crear nada; una linea cuyo
 * SKU no tiene proveedor activo no genera PO (queda documentado). {@link #issueCustomerOrder} registra
 * el documento {@code CUSTOMER} de referencia: no altera totales ni estado de la orden interna.</p>
 */
@Service
public class PurchaseOrderService {

    static final String AGGREGATE_TYPE = "PurchaseOrder";
    static final int EVENT_VERSION = 1;

    private final PurchaseOrderRepository purchaseOrders;
    private final SupplierSourcingPort sourcing;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public PurchaseOrderService(PurchaseOrderRepository purchaseOrders, SupplierSourcingPort sourcing,
                                OutboxWriter outboxWriter, Clock clock) {
        this.purchaseOrders = purchaseOrders;
        this.sourcing = sourcing;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    /** Emite una PO SUPPLIER en DRAFT por cada proveedor de las lineas de la orden. */
    @Transactional
    @Audited(action = "PurchaseOrdersIssued", resourceType = "SalesOrder")
    public List<PurchaseOrderResponse> issueSupplierOrders(SalesOrder order, UUID actorId) {
        UUID tenantId = order.getTenantId();
        Map<UUID, List<PurchaseOrderLine>> bySupplier = new LinkedHashMap<>();
        Map<UUID, String> currencyBySupplier = new LinkedHashMap<>();
        for (SalesOrderLine line : order.getLines()) {
            Optional<SupplierSourcingPort.Source> source = sourcing.sourceForSku(tenantId, line.getSkuId());
            if (source.isEmpty()) {
                continue;
            }
            SupplierSourcingPort.Source found = source.get();
            bySupplier.computeIfAbsent(found.supplierId(), key -> new ArrayList<>())
                    .add(PurchaseOrderLine.create(line.getId(), line.getSkuId(), line.getQuantity(), found.unitCost()));
            currencyBySupplier.putIfAbsent(found.supplierId(), found.currency());
        }
        List<PurchaseOrderResponse> issued = new ArrayList<>();
        for (Map.Entry<UUID, List<PurchaseOrderLine>> group : bySupplier.entrySet()) {
            UUID supplierId = group.getKey();
            String status = sourcing.supplierStatus(tenantId, supplierId).orElse(null);
            if (!"ACTIVE".equals(status)) {
                throw new DomainException(ErrorCode.SUPPLIER_INACTIVE,
                        "El proveedor " + supplierId + " no esta activo y no se le emite orden de compra");
            }
            PurchaseOrder order1 = PurchaseOrder.supplierOrder(tenantId, nextNumber(tenantId), supplierId, order.getId(),
                    currencyBySupplier.get(supplierId), group.getValue(), actorId, clock.instant());
            PurchaseOrder saved = purchaseOrders.save(order1);
            Map<String, Object> payload = payload(saved);
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "PurchaseOrderIssued", EVENT_VERSION, payload);
            issued.add(PurchaseOrderResponse.from(saved));
        }
        return issued;
    }

    /** Documento CUSTOMER de referencia: se registra sin tocar la orden interna. */
    @Transactional
    @Audited(action = "CustomerPurchaseOrderRecorded", resourceType = "SalesOrder")
    public PurchaseOrderResponse issueCustomerOrder(SalesOrder order, String externalRef, UUID actorId) {
        UUID tenantId = order.getTenantId();
        List<PurchaseOrderLine> lines = order.getLines().stream()
                .map(line -> PurchaseOrderLine.create(line.getId(), line.getSkuId(), line.getQuantity(), null))
                .toList();
        PurchaseOrder po = PurchaseOrder.customerOrder(tenantId, nextNumber(tenantId), order.getPartnerId(),
                order.getId(), externalRef, order.getCurrency(), lines, actorId, clock.instant());
        PurchaseOrder saved = purchaseOrders.save(po);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "CustomerPurchaseOrderRecorded", EVENT_VERSION,
                payload(saved));
        return PurchaseOrderResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<PurchaseOrderResponse> list(UUID orderId) {
        UUID tenantId = TenantContextHolder.require();
        List<PurchaseOrder> found = orderId == null ? purchaseOrders.findByTenantId(tenantId)
                : purchaseOrders.findByOrderId(tenantId, orderId);
        return found.stream().map(PurchaseOrderResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public PurchaseOrderResponse get(UUID id) {
        return PurchaseOrderResponse.from(purchaseOrders.findById(id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Orden de compra no encontrada: " + id)));
    }

    private String nextNumber(UUID tenantId) {
        return String.format("PO-%06d", purchaseOrders.countByTenantId(tenantId) + 1);
    }

    static Map<String, Object> payload(PurchaseOrder order) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("purchaseOrderId", order.getId().toString());
        payload.put("poNumber", order.getPoNumber());
        payload.put("type", order.getType().name());
        if (order.getSupplierId() != null) {
            payload.put("supplierId", order.getSupplierId().toString());
        }
        if (order.getPartnerId() != null) {
            payload.put("partnerId", order.getPartnerId().toString());
        }
        if (order.getOrderId() != null) {
            payload.put("orderId", order.getOrderId().toString());
        }
        payload.put("status", order.getStatus().name());
        payload.put("currency", order.getCurrency());
        payload.put("total", order.getTotal());
        payload.put("lineCount", order.getLines().size());
        return payload;
    }
}

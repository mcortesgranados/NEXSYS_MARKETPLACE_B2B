package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.Supplier;
import com.nexsys.marketplace.network.domain.SupplierProduct;
import com.nexsys.marketplace.network.domain.SupplierProductRepository;
import com.nexsys.marketplace.network.domain.SupplierPurchaseOrder;
import com.nexsys.marketplace.network.domain.SupplierPurchaseOrderRepository;
import com.nexsys.marketplace.network.domain.SupplierRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Red comercial, proveedores (WF-06): alta de proveedores, catalogo de productos con su costo, baja
 * (evento {@code SupplierDeactivated}) y ordenes a proveedor.
 *
 * <p>El costo es informacion interna: {@link #listPublic()} devuelve {@link SupplierPublicView} sin
 * {@code unitCost}, {@code supplierSku} ni {@code leadTimeDays}; el detalle con costos solo lo consume
 * un rol interno (el controlador exige {@code supplier:write}). Un proveedor {@code INACTIVE} no admite
 * nuevas ordenes a proveedor ({@code 409 SUPPLIER_INACTIVE}).</p>
 */
@Service
public class SupplierCatalogService {

    private static final String AGGREGATE_TYPE = "Supplier";
    private static final int EVENT_VERSION = 1;

    private final SupplierRepository suppliers;
    private final SupplierProductRepository products;
    private final SupplierPurchaseOrderRepository purchaseOrders;
    private final OutboxWriter outboxWriter;

    public SupplierCatalogService(SupplierRepository suppliers, SupplierProductRepository products,
                                  SupplierPurchaseOrderRepository purchaseOrders, OutboxWriter outboxWriter) {
        this.suppliers = suppliers;
        this.products = products;
        this.purchaseOrders = purchaseOrders;
        this.outboxWriter = outboxWriter;
    }

    @Transactional
    @Audited(action = "SupplierRegistered", resourceType = "Supplier")
    public SupplierResponse register(RegisterSupplierRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Supplier supplier = Supplier.register(UUID.randomUUID(), tenantId, request.code(), request.legalName(),
                request.type(), request.country(), request.taxId());
        if (suppliers.existsByCode(tenantId, supplier.getCode())) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un proveedor con el codigo " + supplier.getCode());
        }
        return SupplierResponse.from(suppliers.save(supplier));
    }

    @Transactional
    @Audited(action = "SupplierProductAdded", resourceType = "SupplierProduct")
    public SupplierProductResponse addProduct(UUID supplierId, AddSupplierProductRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Supplier supplier = requireSupplier(tenantId, supplierId);
        if (!supplier.isActive()) {
            throw new DomainException(ErrorCode.SUPPLIER_INACTIVE,
                    "El proveedor " + supplier.getCode() + " esta inactivo");
        }
        SupplierProduct product = SupplierProduct.create(UUID.randomUUID(), tenantId, supplierId, null,
                request.supplierSku(), request.name(), request.unitCost(), request.currency(),
                request.leadTimeDays(), request.minimumQuantity());
        if (products.existsBySupplierSku(tenantId, supplierId, product.getSupplierSku())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "El proveedor ya tiene un producto con el SKU " + product.getSupplierSku());
        }
        return SupplierProductResponse.from(products.save(product));
    }

    @Transactional
    @Audited(action = "SupplierDeactivated", resourceType = "Supplier")
    public SupplierResponse deactivate(UUID supplierId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Supplier supplier = requireSupplier(tenantId, supplierId);
        supplier.deactivate(Instant.now());
        Supplier saved = suppliers.save(supplier);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("supplierId", saved.getId().toString());
        payload.put("code", saved.getCode());
        payload.put("deactivatedAt", saved.getDeactivatedAt().toString());
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "SupplierDeactivated", EVENT_VERSION, payload);
        return SupplierResponse.from(saved);
    }

    /** Vista publica del reseller: proveedores con su catalogo sin datos de costo. */
    @Transactional(readOnly = true)
    public List<SupplierPublicView> listPublic() {
        UUID tenantId = TenantContextHolder.require();
        return suppliers.findAll(tenantId).stream()
                .map(supplier -> SupplierPublicView.from(supplier, products.findBySupplierId(tenantId, supplier.getId())))
                .toList();
    }

    /** Vista interna con costos y lead time; el controlador exige {@code supplier:write}. */
    @Transactional(readOnly = true)
    public List<SupplierProductResponse> listProducts(UUID supplierId) {
        UUID tenantId = TenantContextHolder.require();
        requireSupplier(tenantId, supplierId);
        return products.findBySupplierId(tenantId, supplierId).stream().map(SupplierProductResponse::from).toList();
    }

    @Transactional
    @Audited(action = "SupplierPurchaseOrderCreated", resourceType = "SupplierPurchaseOrder")
    public SupplierPurchaseOrderResponse createPurchaseOrder(UUID supplierId, CreateSupplierPurchaseOrderRequest request,
                                                             UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Supplier supplier = requireSupplier(tenantId, supplierId);
        if (!supplier.isActive()) {
            throw new DomainException(ErrorCode.SUPPLIER_INACTIVE,
                    "El proveedor " + supplier.getCode() + " esta inactivo; no admite nuevas ordenes a proveedor");
        }
        SupplierPurchaseOrder purchaseOrder = SupplierPurchaseOrder.create(UUID.randomUUID(), tenantId, supplierId,
                request.orderId(), request.currency(), request.total(), request.requestedDate(),
                request.externalRef(), actorId);
        return SupplierPurchaseOrderResponse.from(purchaseOrders.save(purchaseOrder));
    }

    private Supplier requireSupplier(UUID tenantId, UUID supplierId) {
        return suppliers.findById(tenantId, supplierId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Proveedor no encontrado"));
    }
}

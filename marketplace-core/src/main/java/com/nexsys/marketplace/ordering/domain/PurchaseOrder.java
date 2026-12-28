package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Orden de compra (WF-28): {@code CUSTOMER} es el documento de referencia del cliente (no reemplaza la
 * orden interna ni toca sus totales) y {@code SUPPLIER} agrupa lineas de una orden de venta por
 * proveedor. Nace en {@code DRAFT}; una PO de proveedor no se emite si el proveedor esta inactivo
 * ({@code 409 SUPPLIER_INACTIVE}). {@code poNumber} es unico por tenant.
 */
@Entity
@Table(name = "purchase_order")
public class PurchaseOrder {

    public enum Type {
        CUSTOMER,
        SUPPLIER
    }

    public enum Status {
        DRAFT,
        PLACED,
        CANCELLED
    }

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "po_number", nullable = false, length = 32, updatable = false)
    private String poNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, updatable = false)
    private Type type;

    @Column(name = "partner_id", updatable = false)
    private UUID partnerId;

    @Column(name = "supplier_id", updatable = false)
    private UUID supplierId;

    @Column(name = "order_id", updatable = false)
    private UUID orderId;

    @Column(name = "external_ref", length = 64)
    private String externalRef;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal total;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Version
    private long version;

    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    protected PurchaseOrder() {
        // Requerido por JPA.
    }

    private PurchaseOrder(UUID tenantId, String poNumber, Type type, UUID partnerId, UUID supplierId, UUID orderId,
                          String externalRef, String currency, List<PurchaseOrderLine> lines, UUID createdBy,
                          Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.poNumber = Objects.requireNonNull(poNumber, "poNumber");
        this.type = Objects.requireNonNull(type, "type");
        this.partnerId = partnerId;
        this.supplierId = supplierId;
        this.orderId = orderId;
        this.externalRef = externalRef;
        this.status = Status.DRAFT;
        this.currency = normalizeCurrency(currency);
        this.createdAt = now;
        this.createdBy = createdBy;
        if (lines == null || lines.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Una orden de compra debe tener al menos una linea");
        }
        for (PurchaseOrderLine line : lines) {
            line.attachTo(this);
            this.lines.add(line);
        }
        this.total = this.lines.stream().map(PurchaseOrderLine::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(4, RoundingMode.HALF_UP);
    }

    /** PO de proveedor que agrupa las lineas de una orden de venta para ese proveedor. */
    public static PurchaseOrder supplierOrder(UUID tenantId, String poNumber, UUID supplierId, UUID orderId,
                                              String currency, List<PurchaseOrderLine> lines, UUID createdBy, Instant now) {
        Objects.requireNonNull(supplierId, "supplierId");
        return new PurchaseOrder(tenantId, poNumber, Type.SUPPLIER, null, supplierId, orderId, null, currency, lines,
                createdBy, now);
    }

    /** PO del cliente: documento de referencia; no altera totales ni estado de la orden interna. */
    public static PurchaseOrder customerOrder(UUID tenantId, String poNumber, UUID partnerId, UUID orderId,
                                              String externalRef, String currency, List<PurchaseOrderLine> lines,
                                              UUID createdBy, Instant now) {
        Objects.requireNonNull(partnerId, "partnerId");
        return new PurchaseOrder(tenantId, poNumber, Type.CUSTOMER, partnerId, null, orderId, externalRef, currency,
                lines, createdBy, now);
    }

    /** {@code DRAFT -> PLACED}: la PO sale hacia el proveedor o el cliente. */
    public void place() {
        if (status != Status.DRAFT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden de compra DRAFT puede emitirse; estado actual: " + status);
        }
        this.status = Status.PLACED;
    }

    public void cancel() {
        if (status == Status.CANCELLED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La orden de compra ya esta CANCELLED");
        }
        this.status = Status.CANCELLED;
    }

    private static String normalizeCurrency(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda es obligatoria");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("^[A-Z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe tener 3 letras ISO 4217");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getPoNumber() {
        return poNumber;
    }

    public Type getType() {
        return type;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getExternalRef() {
        return externalRef;
    }

    public Status getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public long getVersion() {
        return version;
    }

    public List<PurchaseOrderLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}

package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.UUID;

/**
 * Linea de la orden: precio congelado (unitario, descuento, impuesto y total), cantidad y estado de
 * reserva. Pertenece al agregado {@link SalesOrder}: solo el agregado la crea y la mueve.
 */
@Entity
@Table(name = "sales_order_line")
public class SalesOrderLine {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private SalesOrder salesOrder;

    /** Desnormalizado para RLS (mismo patron que V3). */
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(name = "term_months", updatable = false)
    private Integer termMonths;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal unitPrice;

    @Column(name = "discount_amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal discountAmount;

    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal taxAmount;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal total;

    @Column(name = "reservation_id")
    private UUID reservationId;

    /**
     * Unidades ya entregadas por la logistica (WF-38, V17): la alimenta la entrega del envio
     * ({@code ShipmentDelivered}) y es la base para validar el RMA (no se devuelve lo no entregado).
     */
    @Column(name = "delivered_quantity", nullable = false)
    private int deliveredQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private LineStatus status;

    protected SalesOrderLine() {
        // Requerido por JPA.
    }

    private SalesOrderLine(UUID id, int lineNo, OrderLineDraft draft) {
        this.id = Objects.requireNonNull(id, "id");
        this.lineNo = lineNo;
        this.skuId = requireSku(draft.skuId());
        this.quantity = requireQuantity(draft.quantity());
        this.termMonths = requireTerm(draft.termMonths());
        this.unitPrice = requireAmount(draft.unitPrice(), "El precio unitario");
        this.discountAmount = requireAmount(draft.discountAmount(), "El descuento");
        this.taxAmount = requireAmount(draft.taxAmount(), "El impuesto");
        this.total = calculateTotal();
        this.status = LineStatus.OPEN;
    }

    static SalesOrderLine create(int lineNo, OrderLineDraft draft) {
        return new SalesOrderLine(UUID.randomUUID(), lineNo, draft);
    }

    void attachTo(SalesOrder order) {
        this.salesOrder = order;
        this.tenantId = order.getTenantId();
    }

    /** Registra la reserva de inventario que la confirma (WF-26: HELD o CONFIRMED por linea). */
    void reserve(UUID reservationId, LineStatus reservationStatus) {
        if (reservationStatus != LineStatus.HELD && reservationStatus != LineStatus.CONFIRMED) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Una linea solo puede reservarse en HELD o CONFIRMED");
        }
        this.reservationId = Objects.requireNonNull(reservationId, "reservationId");
        this.status = reservationStatus;
    }

    void markBackorder() {
        this.status = LineStatus.BACKORDER;
    }

    /** Libera la reserva viva de la linea; el llamador (la orden) decide que hacer con el cupo. */
    UUID release() {
        UUID released = this.reservationId;
        this.status = LineStatus.RELEASED;
        return released;
    }

    /**
     * Registra la entrega logistica de {@code quantity} unidades (WF-38): solo sobre una linea con
     * reserva viva ({@code HELD}/{@code CONFIRMED}) y sin pasar la cantidad pedida. La invariante
     * {@code delivered_quantity <= quantity} tiene ademas un CHECK en base (V17).
     */
    void deliver(int quantity) {
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad entregada debe ser positiva");
        }
        if (status != LineStatus.HELD && status != LineStatus.CONFIRMED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La linea " + lineNo + " no tiene reserva viva (estado " + status + ") y no puede recibir entregas");
        }
        if (deliveredQuantity + quantity > this.quantity) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "La entrega de la linea " + lineNo + " supera lo pedido: entregado " + deliveredQuantity
                            + " + " + quantity + " > " + this.quantity);
        }
        this.deliveredQuantity += quantity;
    }

    /** True cuando la linea ya entrego todas sus unidades pedidas. */
    public boolean isFullyDelivered() {
        return deliveredQuantity == quantity;
    }

    private BigDecimal calculateTotal() {
        BigDecimal gross = grossAmount();
        if (discountAmount.compareTo(gross) > 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El descuento de la linea " + lineNo + " no puede superar el valor de la linea");
        }
        return gross.subtract(discountAmount).add(taxAmount).setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal grossAmount() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(4, RoundingMode.HALF_UP);
    }

    private static UUID requireSku(UUID skuId) {
        if (skuId == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El SKU de la linea es obligatorio");
        }
        return skuId;
    }

    private static int requireQuantity(int quantity) {
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad de la linea debe ser mayor que cero");
        }
        return quantity;
    }

    private static Integer requireTerm(Integer termMonths) {
        if (termMonths != null && termMonths <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El termino en meses debe ser positivo");
        }
        return termMonths;
    }

    private static BigDecimal requireAmount(BigDecimal raw, String label) {
        if (raw == null) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        if (raw.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, label + " no puede ser negativo");
        }
        return raw.setScale(4, RoundingMode.HALF_UP);
    }

    public UUID getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public int getQuantity() {
        return quantity;
    }

    public Integer getTermMonths() {
        return termMonths;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public BigDecimal getTaxAmount() {
        return taxAmount;
    }

    public BigDecimal getGrossAmount() {
        return grossAmount();
    }

    public BigDecimal getTotal() {
        return total;
    }

    public UUID getReservationId() {
        return reservationId;
    }

    public int getDeliveredQuantity() {
        return deliveredQuantity;
    }

    public LineStatus getStatus() {
        return status;
    }
}

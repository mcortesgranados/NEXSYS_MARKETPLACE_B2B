package com.nexsys.marketplace.billing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "invoice_line")
public class InvoiceLine {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private Invoice invoice;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "order_line_id", updatable = false)
    private UUID orderLineId;

    @Column(nullable = false, length = 500, updatable = false)
    private String description;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal unitPrice;

    @Column(name = "net_amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal netAmount;

    @Column(name = "tax_rate", nullable = false, precision = 9, scale = 4, updatable = false)
    private BigDecimal taxRate;

    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal taxAmount;

    @Column(name = "rounding_adjustment", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal roundingAdjustment;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal total;

    protected InvoiceLine() {
        // Requerido por JPA.
    }

    private InvoiceLine(int lineNo, InvoiceLineDraft draft) {
        this.id = UUID.randomUUID();
        this.lineNo = lineNo;
        this.orderLineId = draft.orderLineId();
        this.description = requireDescription(draft.description());
        this.quantity = requireQuantity(draft.quantity());
        this.unitPrice = requireNonNegative(draft.unitPrice(), "El precio unitario");
        this.netAmount = requireNonNegative(draft.netAmount(), "El importe neto");
        this.taxRate = requireNonNegative(draft.taxRate(), "La tasa de impuesto");
        this.taxAmount = requireNonNegative(draft.taxAmount(), "El impuesto");
        this.roundingAdjustment = draft.roundingAdjustment() == null
                ? BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP)
                : draft.roundingAdjustment().setScale(4, RoundingMode.HALF_UP);
        this.total = requireNonNegative(draft.total(), "El total de la linea");
    }

    static InvoiceLine create(int lineNo, InvoiceLineDraft draft) {
        return new InvoiceLine(lineNo, Objects.requireNonNull(draft, "draft"));
    }

    void attachTo(Invoice invoice) {
        this.invoice = invoice;
        this.tenantId = invoice.getTenantId();
    }

    private static String requireDescription(String value) {
        if (value == null || value.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La descripcion de la linea es obligatoria");
        }
        String trimmed = value.trim();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500);
    }

    private static int requireQuantity(int value) {
        if (value <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad facturada debe ser mayor que cero");
        }
        return value;
    }

    private static BigDecimal requireNonNegative(BigDecimal value, String label) {
        if (value == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, label + " es obligatorio");
        }
        if (value.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, label + " no puede ser negativo");
        }
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    public UUID getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getOrderLineId() {
        return orderLineId;
    }

    public String getDescription() {
        return description;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getNetAmount() {
        return netAmount;
    }

    public BigDecimal getTaxRate() {
        return taxRate;
    }

    public BigDecimal getTaxAmount() {
        return taxAmount;
    }

    public BigDecimal getRoundingAdjustment() {
        return roundingAdjustment;
    }

    public BigDecimal getTotal() {
        return total;
    }
}

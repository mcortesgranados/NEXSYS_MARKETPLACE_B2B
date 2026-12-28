package com.nexsys.marketplace.logistics.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * RMA (agregado raiz de {@code logistics}, WF-39): {@code REQUESTED -> APPROVED -> RECEIVED -> CLOSED}
 * (reposicion) o {@code CREDITED} (baja con nota credito); alterno {@code REJECTED}. Solo existe para
 * cantidad ya entregada de una linea de orden y no puede superar lo entregado.
 */
@Entity
@Table(name = "rma")
public class Rma {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "order_line_id", nullable = false, updatable = false)
    private UUID orderLineId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "serial_id", updatable = false)
    private UUID serialId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(nullable = false, length = 500, updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RmaStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private RmaResolution resolution;

    @Column(name = "stock_node_id", updatable = false)
    private UUID stockNodeId;

    @Column(name = "credit_note_id")
    private UUID creditNoteId;

    @Column(name = "credit_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal creditAmount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Rma() {
        // Requerido por JPA.
    }

    private Rma(UUID tenantId, UUID orderId, UUID orderLineId, UUID skuId, UUID serialId, int quantity, String reason,
                UUID stockNodeId, BigDecimal creditAmount, Instant now) {
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad del RMA debe ser positiva");
        }
        if (reason == null || reason.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El RMA exige un motivo");
        }
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.orderId = Objects.requireNonNull(orderId, "orderId");
        this.orderLineId = Objects.requireNonNull(orderLineId, "orderLineId");
        this.skuId = Objects.requireNonNull(skuId, "skuId");
        this.serialId = serialId;
        this.quantity = quantity;
        this.reason = reason.trim();
        this.status = RmaStatus.REQUESTED;
        this.stockNodeId = stockNodeId;
        this.creditAmount = creditAmount == null ? BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP)
                : creditAmount.setScale(4, RoundingMode.HALF_UP);
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Rma requested(UUID tenantId, UUID orderId, UUID orderLineId, UUID skuId, UUID serialId, int quantity,
                                String reason, UUID stockNodeId, BigDecimal creditAmount, Instant now) {
        return new Rma(tenantId, orderId, orderLineId, skuId, serialId, quantity, reason, stockNodeId, creditAmount, now);
    }

    /** {@code REQUESTED -> APPROVED}. */
    public void approve(Instant now) {
        requireStatus(RmaStatus.REQUESTED, "Solo un RMA REQUESTED puede aprobarse");
        this.status = RmaStatus.APPROVED;
        this.updatedAt = now;
    }

    /** {@code REQUESTED -> REJECTED}. */
    public void reject(Instant now) {
        requireStatus(RmaStatus.REQUESTED, "Solo un RMA REQUESTED puede rechazarse");
        this.status = RmaStatus.REJECTED;
        this.updatedAt = now;
    }

    /**
     * {@code APPROVED -> RECEIVED}; con {@code RESTOCK} repone stock y cierra el RMA en el acto
     * ({@code CLOSED}). Con {@code SCRAP} queda {@code RECEIVED} hasta que se emita la nota credito.
     */
    public void receive(RmaResolution nextResolution, Instant now) {
        requireStatus(RmaStatus.APPROVED, "Solo un RMA APPROVED puede recibirse");
        if (nextResolution == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El RMA exige una resolucion (RESTOCK o SCRAP)");
        }
        this.resolution = nextResolution;
        this.status = RmaStatus.RECEIVED;
        this.updatedAt = now;
        if (nextResolution == RmaResolution.RESTOCK) {
            this.status = RmaStatus.CLOSED;
        }
    }

    /** {@code RECEIVED (SCRAP) -> CREDITED} con la nota credito emitida por Billing. */
    public void credit(UUID noteId, BigDecimal amount, Instant now) {
        requireStatus(RmaStatus.RECEIVED, "Solo un RMA RECEIVED puede acreditarse");
        if (resolution != RmaResolution.SCRAP) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo un RMA sin reposicion (SCRAP) se acredita con nota credito");
        }
        if (noteId == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El RMA acreditado exige la nota credito");
        }
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount.setScale(4, RoundingMode.HALF_UP);
        if (value.compareTo(creditAmount) != 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El importe de la nota credito (" + value + ") no cuadra con el del RMA (" + creditAmount + ")");
        }
        this.creditNoteId = noteId;
        this.creditAmount = value;
        this.status = RmaStatus.CREDITED;
        this.updatedAt = now;
    }

    /** {@code RECEIVED -> CLOSED}: cierre manual de un RMA recibido sin nota credito. */
    public void close(Instant now) {
        requireStatus(RmaStatus.RECEIVED, "Solo un RMA RECEIVED puede cerrarse");
        this.status = RmaStatus.CLOSED;
        this.updatedAt = now;
    }

    private void requireStatus(RmaStatus expected, String message) {
        if (status != expected) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, message + "; estado actual: " + status);
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getOrderLineId() {
        return orderLineId;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public UUID getSerialId() {
        return serialId;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getReason() {
        return reason;
    }

    public RmaStatus getStatus() {
        return status;
    }

    public RmaResolution getResolution() {
        return resolution;
    }

    public UUID getStockNodeId() {
        return stockNodeId;
    }

    public UUID getCreditNoteId() {
        return creditNoteId;
    }

    public BigDecimal getCreditAmount() {
        return creditAmount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }
}

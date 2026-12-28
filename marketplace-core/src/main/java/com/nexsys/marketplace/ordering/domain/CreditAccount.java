package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Libro de cupo de credito de un partner en una moneda (WF-27, P-17).
 *
 * <p>{@code limitAmount} es la linea aprobada; {@code reservedAmount} el cupo comprometido por ordenes
 * confirmadas y aun no facturadas; {@code consumedAmount} lo facturado pendiente de pago. El disponible
 * es {@code limitAmount - reservedAmount - consumedAmount} y nunca puede ser negativo: cada movimiento
 * valida el saldo y la base lo refuerza con {@code CHECK (reserved + consumed <= limit)}. La
 * concurrencia se resuelve con {@code @Version} (bloqueo optimista) mas la lectura con bloqueo
 * pesimista que hace {@code CreditService} antes de reservar.</p>
 */
@Entity
@Table(name = "credit_account")
public class CreditAccount {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "limit_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal limitAmount;

    @Column(name = "reserved_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal reservedAmount;

    @Column(name = "consumed_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal consumedAmount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected CreditAccount() {
        // Requerido por JPA.
    }

    private CreditAccount(UUID tenantId, UUID partnerId, String currency, BigDecimal limitAmount, Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.currency = normalizeCurrency(currency);
        this.limitAmount = normalize(limitAmount, "El limite de credito");
        this.reservedAmount = zero();
        this.consumedAmount = zero();
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Abre la linea de credito del partner en la moneda; el limite puede ser cero. */
    public static CreditAccount open(UUID tenantId, UUID partnerId, String currency, BigDecimal limitAmount,
                                     Instant now) {
        return new CreditAccount(tenantId, partnerId, currency, limitAmount, now);
    }

    public BigDecimal available() {
        return limitAmount.subtract(reservedAmount).subtract(consumedAmount).setScale(4, RoundingMode.HALF_UP);
    }

    /** Cambia la linea; no puede quedar por debajo de lo ya reservado y consumido. */
    public void changeLimit(BigDecimal newLimit, Instant now) {
        BigDecimal candidate = normalize(newLimit, "El limite de credito");
        if (candidate.compareTo(reservedAmount.add(consumedAmount)) < 0) {
            throw new DomainException(ErrorCode.INVALID_CREDIT_LIMIT,
                    "El limite no puede ser menor que el cupo reservado y consumido");
        }
        this.limitAmount = candidate;
        this.updatedAt = now;
    }

    /** Orden confirmada: compromete cupo. Sin disponible suficiente -> 409 CREDIT_LIMIT_EXCEEDED (P-17). */
    public void reserve(BigDecimal amount, Instant now) {
        BigDecimal value = positive(amount, "El monto a reservar");
        if (available().compareTo(value) < 0) {
            throw new DomainException(ErrorCode.CREDIT_LIMIT_EXCEEDED,
                    "Cupo disponible insuficiente: disponible " + available().toPlainString());
        }
        this.reservedAmount = reservedAmount.add(value);
        this.updatedAt = now;
    }

    /** Cancelacion: devuelve cupo reservado. */
    public void release(BigDecimal amount, Instant now) {
        BigDecimal value = positive(amount, "El monto a liberar");
        if (reservedAmount.compareTo(value) < 0) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "No hay cupo reservado suficiente para liberar");
        }
        this.reservedAmount = reservedAmount.subtract(value);
        this.updatedAt = now;
    }

    /** Emision de factura: lo reservado pasa a consumido. */
    public void consume(BigDecimal amount, Instant now) {
        BigDecimal value = positive(amount, "El monto a consumir");
        if (reservedAmount.compareTo(value) < 0) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "No hay cupo reservado suficiente para consumir");
        }
        this.reservedAmount = reservedAmount.subtract(value);
        this.consumedAmount = consumedAmount.add(value);
        this.updatedAt = now;
    }

    /**
     * Emision de factura: la reserva de la orden se convierte en consumo por el total facturado. Si la
     * factura supera lo reservado (por impuestos recalculados), exige disponible para la diferencia; si
     * es menor, la diferencia se libera.
     */
    public void settleInvoice(BigDecimal reservedForOrder, BigDecimal invoiceAmount, Instant now) {
        BigDecimal reserved = normalize(reservedForOrder, "El cupo reservado de la orden");
        BigDecimal invoice = normalize(invoiceAmount, "El total de la factura");
        if (reservedAmount.compareTo(reserved) < 0) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "No hay cupo reservado suficiente para la orden facturada");
        }
        BigDecimal extra = invoice.subtract(reserved);
        if (extra.signum() > 0 && available().compareTo(extra) < 0) {
            throw new DomainException(ErrorCode.CREDIT_LIMIT_EXCEEDED,
                    "Cupo disponible insuficiente para cubrir la diferencia de la factura");
        }
        this.reservedAmount = reservedAmount.subtract(reserved);
        this.consumedAmount = consumedAmount.add(invoice);
        this.updatedAt = now;
    }

    /** Pago o nota credito: reduce lo consumido; pagar mas de lo consumido es 422 OVERPAYMENT. */
    public void applyPayment(BigDecimal amount, Instant now) {
        BigDecimal value = positive(amount, "El monto del pago");
        if (consumedAmount.compareTo(value) < 0) {
            throw new DomainException(ErrorCode.OVERPAYMENT,
                    "El pago supera el saldo consumido: consumido " + consumedAmount.toPlainString());
        }
        this.consumedAmount = consumedAmount.subtract(value);
        this.updatedAt = now;
    }

    private static BigDecimal positive(BigDecimal raw, String label) {
        BigDecimal value = normalize(raw, label);
        if (value.signum() <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, label + " debe ser mayor que cero");
        }
        return value;
    }

    private static BigDecimal normalize(BigDecimal raw, String label) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, label + " es obligatorio");
        }
        if (raw.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, label + " no puede ser negativo");
        }
        return raw.setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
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

    public UUID getPartnerId() {
        return partnerId;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getLimitAmount() {
        return limitAmount;
    }

    public BigDecimal getReservedAmount() {
        return reservedAmount;
    }

    public BigDecimal getConsumedAmount() {
        return consumedAmount;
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

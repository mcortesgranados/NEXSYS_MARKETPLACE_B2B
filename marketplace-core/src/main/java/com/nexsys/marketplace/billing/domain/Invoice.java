package com.nexsys.marketplace.billing.domain;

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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Factura del marketplace (WF-31). El libro mayor y la factura fiscal siguen siendo del ERP: aqui se
 * calcula, se congela y se cobra el documento comercial; {@code externalRef} guarda la referencia fiscal.
 */
@Entity
@Table(name = "invoice")
public class Invoice {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 16, updatable = false)
    private InvoiceSourceType sourceType;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    @Column(name = "order_id", updatable = false)
    private UUID orderId;

    @Column(name = "subscription_id", updatable = false)
    private UUID subscriptionId;

    @Column(name = "seat_change_id", updatable = false)
    private UUID seatChangeId;

    @Column(name = "renewal_id", updatable = false)
    private UUID renewalId;

    @Column(name = "invoice_number", length = 32, updatable = false)
    private String invoiceNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvoiceStatus status;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal subtotal;

    @Column(name = "tax_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxTotal;

    @Column(name = "rounding_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal roundingTotal;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal total;

    @Column(name = "fx_rate", nullable = false, precision = 19, scale = 6)
    private BigDecimal fxRate;

    @Column(name = "fx_rate_date")
    private LocalDate fxRateDate;

    @Column(name = "fx_source", length = 80)
    private String fxSource;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "due_at")
    private LocalDate dueAt;

    @Column(name = "external_ref", length = 120)
    private String externalRef;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    private List<InvoiceLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("issuedAt ASC")
    private List<CreditNote> creditNotes = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("allocatedAt ASC")
    private List<PaymentAllocation> payments = new ArrayList<>();

    protected Invoice() {
        // Requerido por JPA.
    }

    private Invoice(UUID tenantId, UUID partnerId, InvoiceSourceType sourceType, UUID sourceId,
                    UUID orderId, UUID subscriptionId, UUID seatChangeId, UUID renewalId,
                    String currency, List<InvoiceLineDraft> drafts, Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.sourceType = Objects.requireNonNull(sourceType, "sourceType");
        this.sourceId = Objects.requireNonNull(sourceId, "sourceId");
        this.orderId = orderId;
        this.subscriptionId = subscriptionId;
        this.seatChangeId = seatChangeId;
        this.renewalId = renewalId;
        validateOrigin();
        this.currency = normalizeCurrency(currency);
        this.status = InvoiceStatus.DRAFT;
        this.createdAt = Objects.requireNonNull(now, "now");
        this.updatedAt = now;
        this.fxRate = BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);

        if (drafts == null || drafts.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Una factura debe tener al menos una linea");
        }
        int lineNo = 1;
        for (InvoiceLineDraft draft : drafts) {
            InvoiceLine line = InvoiceLine.create(lineNo++, Objects.requireNonNull(draft, "linea"));
            line.attachTo(this);
            this.lines.add(line);
        }
        this.subtotal = sum(InvoiceLine::getNetAmount);
        this.taxTotal = sum(InvoiceLine::getTaxAmount);
        this.total = sum(InvoiceLine::getTotal);
        this.roundingTotal = total.subtract(subtotal).subtract(taxTotal).setScale(4, RoundingMode.HALF_UP);
    }

    public static Invoice createDraft(UUID tenantId, UUID partnerId, InvoiceSourceType sourceType, UUID sourceId,
                                      UUID orderId, UUID subscriptionId, UUID seatChangeId, UUID renewalId,
                                      String currency, List<InvoiceLineDraft> drafts, Instant now) {
        return new Invoice(tenantId, partnerId, sourceType, sourceId, orderId, subscriptionId, seatChangeId,
                renewalId, currency, drafts, now);
    }

    /** Emite una factura en DRAFT; solo se emite una vez. */
    public void issue(String invoiceNumber, Instant issuedAt, LocalDate dueAt, BigDecimal fxRate,
                      LocalDate fxRateDate, String fxSource) {
        if (status != InvoiceStatus.DRAFT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una factura en DRAFT puede emitirse; estado actual: " + status);
        }
        if (invoiceNumber == null || invoiceNumber.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El numero de factura es obligatorio");
        }
        if (issuedAt == null || dueAt == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Las fechas de emision y vencimiento son obligatorias");
        }
        if (fxRateDate == null || dueAt.isBefore(fxRateDate)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El vencimiento no puede ser anterior a la emision");
        }
        if (fxRate == null || fxRate.signum() <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La tasa de cambio debe ser positiva");
        }
        if (fxSource == null || fxSource.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La fuente de la tasa de cambio es obligatoria");
        }
        this.invoiceNumber = invoiceNumber.trim();
        this.issuedAt = issuedAt;
        this.dueAt = dueAt;
        this.fxRate = fxRate.setScale(6, RoundingMode.HALF_UP);
        this.fxRateDate = fxRateDate;
        this.fxSource = fxSource.trim();
        this.status = InvoiceStatus.ISSUED;
        this.updatedAt = issuedAt;
    }

    /** Aplica una nota credito; no puede superar el saldo ni dejar la factura negativa. */
    public CreditNote addCreditNote(String reason, BigDecimal amount, Instant now) {
        ensureSettleable("emitir una nota credito");
        BigDecimal value = positive(amount, "El monto de la nota credito");
        if (value.compareTo(outstanding()) > 0) {
            throw new DomainException(ErrorCode.CREDIT_NOTE_EXCEEDS_BALANCE,
                    "La nota credito supera el saldo de la factura: saldo " + outstanding().toPlainString());
        }
        CreditNote note = CreditNote.create(this, reason, value, currency, now);
        this.creditNotes.add(note);
        if (outstanding().signum() == 0) {
            this.status = InvoiceStatus.CREDITED;
        }
        this.updatedAt = now;
        return note;
    }

    /** Aplica un pago parcial o total; sobrepago es 422 OVERPAYMENT. */
    public PaymentAllocation applyPayment(String paymentReference, BigDecimal amount, Instant now) {
        ensureSettleable("aplicar un pago");
        BigDecimal value = positive(amount, "El monto del pago");
        if (value.compareTo(outstanding()) > 0) {
            throw new DomainException(ErrorCode.OVERPAYMENT,
                    "El pago supera el saldo de la factura: saldo " + outstanding().toPlainString());
        }
        PaymentAllocation payment = PaymentAllocation.create(this, paymentReference, value, now);
        this.payments.add(payment);
        this.status = outstanding().signum() == 0 ? InvoiceStatus.PAID : InvoiceStatus.PARTIALLY_PAID;
        this.updatedAt = now;
        return payment;
    }

    /** Marca vencida una factura con saldo y vencimiento anterior a {@code today}. */
    public boolean markOverdue(LocalDate today, Instant now) {
        if (status != InvoiceStatus.ISSUED && status != InvoiceStatus.PARTIALLY_PAID) {
            return false;
        }
        if (dueAt == null || !dueAt.isBefore(today) || outstanding().signum() <= 0) {
            return false;
        }
        this.status = InvoiceStatus.OVERDUE;
        this.updatedAt = now;
        return true;
    }

    /** Anula una factura aun no pagada; libera el origen para una nueva emision. */
    public void voidInvoice(Instant now) {
        if (status != InvoiceStatus.DRAFT && status != InvoiceStatus.ISSUED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una factura DRAFT o ISSUED puede anularse; estado actual: " + status);
        }
        this.status = InvoiceStatus.VOID;
        this.updatedAt = Objects.requireNonNull(now, "now");
    }

    public void setExternalRef(String externalRef) {
        if (externalRef != null && externalRef.length() > 120) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "externalRef excede 120 caracteres");
        }
        this.externalRef = externalRef;
    }

    public BigDecimal outstanding() {
        return total.subtract(creditedAmount()).subtract(paidAmount()).setScale(4, RoundingMode.HALF_UP);
    }

    public BigDecimal paidAmount() {
        return payments.stream().map(PaymentAllocation::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(4, RoundingMode.HALF_UP);
    }

    public BigDecimal creditedAmount() {
        return creditNotes.stream().map(CreditNote::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(4, RoundingMode.HALF_UP);
    }

    private void ensureSettleable(String action) {
        if (status != InvoiceStatus.ISSUED && status != InvoiceStatus.PARTIALLY_PAID && status != InvoiceStatus.OVERDUE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "No se puede " + action + " en una factura " + status);
        }
    }

    private void validateOrigin() {
        boolean valid = switch (sourceType) {
            case ORDER -> orderId != null && orderId.equals(sourceId)
                    && subscriptionId == null && seatChangeId == null && renewalId == null;
            case SUBSCRIPTION -> subscriptionId != null && subscriptionId.equals(sourceId)
                    && orderId == null && seatChangeId == null && renewalId == null;
            case SEAT_CHANGE -> seatChangeId != null && seatChangeId.equals(sourceId)
                    && orderId == null && subscriptionId == null && renewalId == null;
            case RENEWAL -> renewalId != null && renewalId.equals(sourceId)
                    && orderId == null && subscriptionId == null && seatChangeId == null;
        };
        if (!valid) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El origen de la factura no coincide con su tipo: " + sourceType);
        }
    }

    private static BigDecimal positive(BigDecimal raw, String label) {
        if (raw == null || raw.signum() <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, label + " debe ser mayor que cero");
        }
        return raw.setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal sum(java.util.function.Function<InvoiceLine, BigDecimal> extractor) {
        return lines.stream().map(extractor).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(4, RoundingMode.HALF_UP);
    }

    private static String normalizeCurrency(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda de la factura es obligatoria");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("^[A-Z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe ser ISO 4217");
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

    public InvoiceSourceType getSourceType() {
        return sourceType;
    }

    public UUID getSourceId() {
        return sourceId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }

    public UUID getSeatChangeId() {
        return seatChangeId;
    }

    public UUID getRenewalId() {
        return renewalId;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getTaxTotal() {
        return taxTotal;
    }

    public BigDecimal getRoundingTotal() {
        return roundingTotal;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public BigDecimal getFxRate() {
        return fxRate;
    }

    public LocalDate getFxRateDate() {
        return fxRateDate;
    }

    public String getFxSource() {
        return fxSource;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public LocalDate getDueAt() {
        return dueAt;
    }

    public String getExternalRef() {
        return externalRef;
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

    public List<InvoiceLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public List<CreditNote> getCreditNotes() {
        return Collections.unmodifiableList(creditNotes);
    }

    public List<PaymentAllocation> getPayments() {
        return Collections.unmodifiableList(payments);
    }
}

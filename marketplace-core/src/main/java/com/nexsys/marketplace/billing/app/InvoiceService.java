package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.CreditNote;
import com.nexsys.marketplace.billing.domain.Invoice;
import com.nexsys.marketplace.billing.domain.InvoiceCreditPort;
import com.nexsys.marketplace.billing.domain.InvoiceLineDraft;
import com.nexsys.marketplace.billing.domain.InvoiceOrderPort;
import com.nexsys.marketplace.billing.domain.InvoiceRepository;
import com.nexsys.marketplace.billing.domain.InvoiceSourceType;
import com.nexsys.marketplace.billing.domain.InvoiceStatus;
import com.nexsys.marketplace.billing.domain.InvoiceTaxPort;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class InvoiceService {

    static final String AGGREGATE_TYPE = "Invoice";
    static final int EVENT_VERSION = 1;
    private static final List<String> AGING_BUCKETS = List.of("CURRENT", "0-30", "31-60", "61-90", "90+");

    private final InvoiceRepository invoices;
    private final InvoiceOrderPort orders;
    private final InvoiceCalculator calculator;
    private final InvoiceNumberGenerator numbers;
    private final InvoiceCreditPort credit;
    private final OutboxWriter outboxWriter;
    private final TransactionTemplate transactions;
    private final InvoiceTaxPort taxPort;
    private final InvoiceTaxSource taxSource;
    private final Clock clock;

    public InvoiceService(InvoiceRepository invoices, InvoiceOrderPort orders, InvoiceCalculator calculator,
                          InvoiceNumberGenerator numbers, InvoiceCreditPort credit, OutboxWriter outboxWriter,
                          TransactionTemplate transactions, InvoiceTaxPort taxPort, InvoiceTaxSource taxSource,
                          Clock clock) {
        this.invoices = invoices;
        this.orders = orders;
        this.calculator = calculator;
        this.numbers = numbers;
        this.credit = credit;
        this.outboxWriter = outboxWriter;
        this.transactions = transactions;
        this.taxPort = taxPort;
        this.taxSource = taxSource;
        this.clock = clock;
    }

    /**
     * Emite la factura de una suscripcion, un cambio de asientos o una renovacion (E10): fuente unica
     * por origen (INVOICE_ALREADY_EXISTS), impuesto con la tasa vigente del SKU y el pais de consumo,
     * numero de factura y InvoiceIssued. No toca el libro de cupo de ordenes.
     */
    public InvoiceResponse issueFromSubscription(SubscriptionInvoiceRequest request) {
        return transactions.execute(status -> {
            UUID tenantId = TenantContextHolder.require();
            invoices.findActiveBySource(request.sourceType(), request.sourceId()).ifPresent(existing -> {
                throw new DomainException(ErrorCode.INVOICE_ALREADY_EXISTS,
                        "El origen ya tiene una factura activa: " + existing.getInvoiceNumber());
            });
            Instant now = clock.instant();
            LocalDate issueDate = LocalDate.now(clock);
            BigDecimal net = request.netAmount().setScale(4, RoundingMode.HALF_UP);
            String country = taxSource.country(tenantId, request.endCustomerId());
            String category = taxSource.taxCategory(tenantId, request.skuId());
            InvoiceTaxPort.TaxResult tax = taxPort.tax(net, request.currency(), country, category, issueDate);
            BigDecimal rate = tax.rate().setScale(4, RoundingMode.HALF_UP);
            BigDecimal taxAmount = tax.taxAmount().setScale(4, RoundingMode.HALF_UP);
            BigDecimal total = net.add(taxAmount).setScale(4, RoundingMode.HALF_UP);
            int quantity = Math.max(1, request.quantity());
            BigDecimal unitPrice = net.divide(BigDecimal.valueOf(quantity), 4, RoundingMode.HALF_UP);
            InvoiceLineDraft line = new InvoiceLineDraft(null, request.description(), quantity, unitPrice, net, rate,
                    taxAmount, BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP), total);
            String number = numbers.next(tenantId);
            Invoice invoice = Invoice.createDraft(tenantId, request.partnerId(), request.sourceType(), request.sourceId(),
                    null, request.subscriptionId(), request.seatChangeId(), request.renewalId(), request.currency(),
                    List.of(line), now);
            invoice.issue(number, now, issueDate.plusDays(30), BigDecimal.ONE, issueDate,
                    request.sourceType().name() + "_CURRENCY");
            Invoice saved;
            try {
                saved = invoices.saveAndFlush(invoice);
            } catch (DataIntegrityViolationException duplicate) {
                throw new DomainException(ErrorCode.INVOICE_ALREADY_EXISTS,
                        "El origen ya tiene una factura activa o el numero de factura esta repetido");
            }
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "InvoiceIssued", EVENT_VERSION, payload(saved));
            return InvoiceResponse.from(saved);
        });
    }

    /**
     * Aplica una nota credito al saldo de la suscripcion (asientos negativos o cancelacion): primero la
     * factura del documento preferido y luego las de la suscripcion, la mas reciente con saldo suficiente.
     * Si ninguna tiene saldo, no emite nada. Devuelve la factura afectada.
     */
    public java.util.Optional<InvoiceResponse> creditForSubscription(UUID subscriptionId, UUID preferredSourceId,
                                                                      BigDecimal amount, String reason) {
        if (amount == null || amount.signum() <= 0) {
            return java.util.Optional.empty();
        }
        return transactions.execute(status -> {
            Instant now = clock.instant();
            java.util.List<Invoice> candidates = new java.util.ArrayList<>();
            if (preferredSourceId != null) {
                invoices.findActiveBySource(InvoiceSourceType.SEAT_CHANGE, preferredSourceId).ifPresent(candidates::add);
            }
            for (Invoice invoice : invoices.listBySubscription(subscriptionId)) {
                if (candidates.stream().noneMatch(existing -> existing.getId().equals(invoice.getId()))) {
                    candidates.add(invoice);
                }
            }
            for (Invoice invoice : candidates) {
                boolean settleable = invoice.getStatus() == InvoiceStatus.ISSUED
                        || invoice.getStatus() == InvoiceStatus.PARTIALLY_PAID
                        || invoice.getStatus() == InvoiceStatus.OVERDUE;
                if (settleable && invoice.outstanding().compareTo(amount) >= 0) {
                    invoice.addCreditNote(reason, amount, now);
                    Invoice saved = invoices.save(invoice);
                    outboxWriter.append(saved.getTenantId(), AGGREGATE_TYPE, saved.getId(), "CreditNoteIssued",
                            EVENT_VERSION, payload(saved));
                    return java.util.Optional.of(InvoiceResponse.from(saved));
                }
            }
            return java.util.Optional.empty();
        });
    }

    /** Emite una factura de una orden FULFILLED; el origen es unico salvo que la anterior este VOID. */
    public InvoiceResponse issueFromOrder(IssueInvoiceRequest request, UUID actorId) {
        return transactions.execute(status -> {
            UUID tenantId = TenantContextHolder.require();
            InvoiceOrderPort.OrderView order = orders.findOrder(request.orderId())
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Orden no encontrada: " + request.orderId()));
            if (!"FULFILLED".equals(order.status())) {
                throw new DomainException(ErrorCode.ORDER_NOT_FULFILLED,
                        "Solo una orden FULFILLED puede facturarse; estado actual: " + order.status());
            }
            invoices.findActiveBySource(InvoiceSourceType.ORDER, order.id()).ifPresent(existing -> {
                throw new DomainException(ErrorCode.INVOICE_ALREADY_EXISTS,
                        "La orden ya tiene una factura activa: " + existing.getInvoiceNumber());
            });

            Instant now = clock.instant();
            LocalDate issueDate = LocalDate.now(clock);
            LocalDate dueDate = request.dueDate() == null ? issueDate.plusDays(30) : request.dueDate();
            CalculatedInvoice calculated = calculator.calculate(order, issueDate);
            String number = numbers.next(tenantId);
            Invoice invoice = Invoice.createDraft(
                    tenantId, order.partnerId(), InvoiceSourceType.ORDER, order.id(),
                    order.id(), null, null, null, order.currency(), calculated.lines(), now);
            invoice.issue(number, now, dueDate, BigDecimal.ONE, issueDate, "ORDER_CURRENCY");
            Invoice saved;
            try {
                saved = invoices.saveAndFlush(invoice);
            } catch (DataIntegrityViolationException duplicate) {
                throw new DomainException(ErrorCode.INVOICE_ALREADY_EXISTS,
                        "La orden ya tiene una factura activa o el numero de factura esta repetido");
            }
            if (order.total().signum() > 0 || saved.getTotal().signum() > 0) {
                credit.settleInvoice(tenantId, order.partnerId(), order.total(), saved.getTotal(), order.currency());
            }
            outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "InvoiceIssued", EVENT_VERSION,
                    payload(saved));
            return InvoiceResponse.from(saved);
        });
    }

    /** True si el origen ya tiene una factura activa (no VOID); lo usan los consumidores antes de emitir. */
    @Transactional(readOnly = true)
    public boolean hasActiveInvoice(InvoiceSourceType sourceType, UUID sourceId) {
        return invoices.findActiveBySource(sourceType, sourceId).isPresent();
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(UUID id) {
        return InvoiceResponse.from(load(id));
    }

    @Transactional(readOnly = true)
    public List<InvoiceSummaryResponse> list(InvoiceStatus status) {
        UUID tenantId = TenantContextHolder.require();
        return invoices.list(tenantId, status).stream().map(InvoiceSummaryResponse::from).toList();
    }

    /** Nota credito sobre una factura emitida; reduce el saldo y libera cupo consumido. */
    @Audited(action = "CreditNoteIssued", resourceType = "Invoice")
    public InvoiceResponse addCreditNote(UUID invoiceId, CreateCreditNoteRequest request, UUID actorId) {
        return transactions.execute(status -> {
            Invoice invoice = load(invoiceId);
            invoice.addCreditNote(request.reason(), request.amount(), clock.instant());
            Invoice saved = invoices.save(invoice);
            credit.applyPayment(saved.getTenantId(), saved.getPartnerId(), request.amount(), saved.getCurrency());
            outboxWriter.append(saved.getTenantId(), AGGREGATE_TYPE, saved.getId(), "CreditNoteIssued", EVENT_VERSION,
                    payload(saved));
            return InvoiceResponse.from(saved);
        });
    }

    /**
     * Nota credito por integracion sobre la factura activa de una orden (WF-39: RMA sin reposicion).
     * Si la orden no tiene factura activa devuelve vacio y el llamador decide (Logistics responde 409).
     * Aplica la misma contabilidad que {@link #addCreditNote}: reduce el saldo, devuelve cupo consumido
     * y escribe {@code CreditNoteIssued}.
     */
    @Transactional
    public java.util.Optional<CreditNoteResult> creditOrderInvoice(UUID orderId, BigDecimal amount, String reason,
                                                                   UUID actorId) {
        java.util.Optional<Invoice> found = invoices.findActiveBySource(InvoiceSourceType.ORDER, orderId);
        if (found.isEmpty()) {
            return java.util.Optional.empty();
        }
        Invoice invoice = found.get();
        CreditNote note = invoice.addCreditNote(reason, amount, clock.instant());
        Invoice saved = invoices.save(invoice);
        credit.applyPayment(saved.getTenantId(), saved.getPartnerId(), amount, saved.getCurrency());
        outboxWriter.append(saved.getTenantId(), AGGREGATE_TYPE, saved.getId(), "CreditNoteIssued", EVENT_VERSION,
                payload(saved));
        return java.util.Optional.of(new CreditNoteResult(saved.getId(), note.getId(), amount,
                saved.getStatus().name()));
    }

    /** Datos de la nota credito que Billing devuelve a quien la pidio por fachada. */
    public record CreditNoteResult(UUID invoiceId, UUID creditNoteId, BigDecimal amount, String invoiceStatus) {
    }

    /** Aplica un pago parcial o total; el control de idempotencia HTTP lo pone el filtro de WF-29. */
    @Audited(action = "InvoicePaymentApplied", resourceType = "Invoice")
    public InvoiceResponse applyPayment(UUID invoiceId, ApplyPaymentRequest request, UUID actorId) {
        return transactions.execute(status -> {
            Invoice invoice = load(invoiceId);
            invoice.applyPayment(request.paymentReference(), request.amount(), clock.instant());
            Invoice saved = invoices.save(invoice);
            credit.applyPayment(saved.getTenantId(), saved.getPartnerId(), request.amount(), saved.getCurrency());
            return InvoiceResponse.from(saved);
        });
    }

    /** Job invoice-overdue: marca vencidas las facturas con saldo; idempotente por estado. */
    @Transactional
    public int markOverdue(UUID tenantId, LocalDate today) {
        int changed = 0;
        Instant now = clock.instant();
        List<Invoice> candidates = invoices.listByStatuses(tenantId,
                List.of(InvoiceStatus.ISSUED, InvoiceStatus.PARTIALLY_PAID));
        for (Invoice invoice : candidates) {
            if (invoice.markOverdue(today, now)) {
                Invoice saved = invoices.save(invoice);
                outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "InvoiceOverdue", EVENT_VERSION,
                        payload(saved));
                changed++;
            }
        }
        return changed;
    }

    @Transactional(readOnly = true)
    public List<AgingBucketResponse> aging(LocalDate asOf) {
        UUID tenantId = TenantContextHolder.require();
        Map<String, Accumulator> buckets = new LinkedHashMap<>();
        for (String bucket : AGING_BUCKETS) {
            buckets.put(bucket, new Accumulator());
        }
        for (Invoice invoice : invoices.listByStatuses(tenantId,
                List.of(InvoiceStatus.ISSUED, InvoiceStatus.PARTIALLY_PAID, InvoiceStatus.OVERDUE))) {
            BigDecimal balance = invoice.outstanding();
            if (balance.signum() <= 0) {
                continue;
            }
            String bucket = bucket(invoice, asOf);
            buckets.get(bucket).add(balance);
        }
        List<AgingBucketResponse> result = new ArrayList<>();
        buckets.forEach((name, accumulator) -> result.add(
                new AgingBucketResponse(name, accumulator.count, accumulator.balance)));
        return result;
    }

    private static String bucket(Invoice invoice, LocalDate asOf) {
        if (invoice.getDueAt() == null || !invoice.getDueAt().isBefore(asOf)) {
            return "CURRENT";
        }
        long days = ChronoUnit.DAYS.between(invoice.getDueAt(), asOf);
        if (days <= 30) {
            return "0-30";
        }
        if (days <= 60) {
            return "31-60";
        }
        if (days <= 90) {
            return "61-90";
        }
        return "90+";
    }

    private Invoice load(UUID id) {
        return invoices.findById(id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Factura no encontrada: " + id));
    }

    private static Map<String, Object> payload(Invoice invoice) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("invoiceId", invoice.getId().toString());
        payload.put("invoiceNumber", invoice.getInvoiceNumber());
        payload.put("status", invoice.getStatus().name());
        payload.put("orderId", invoice.getOrderId() == null ? null : invoice.getOrderId().toString());
        payload.put("partnerId", invoice.getPartnerId().toString());
        payload.put("currency", invoice.getCurrency());
        payload.put("subtotal", invoice.getSubtotal());
        payload.put("taxTotal", invoice.getTaxTotal());
        payload.put("roundingTotal", invoice.getRoundingTotal());
        payload.put("total", invoice.getTotal());
        payload.put("outstanding", invoice.outstanding());
        payload.put("dueAt", invoice.getDueAt() == null ? null : invoice.getDueAt().toString());
        return payload;
    }

    private static final class Accumulator {
        private int count;
        private BigDecimal balance = BigDecimal.ZERO;

        void add(BigDecimal amount) {
            count++;
            balance = balance.add(amount);
        }

        int count() {
            return count;
        }

        BigDecimal balance() {
            return balance;
        }
    }
}

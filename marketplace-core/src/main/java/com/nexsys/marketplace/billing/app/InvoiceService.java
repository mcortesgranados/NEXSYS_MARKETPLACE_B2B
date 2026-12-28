package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.Invoice;
import com.nexsys.marketplace.billing.domain.InvoiceCreditPort;
import com.nexsys.marketplace.billing.domain.InvoiceOrderPort;
import com.nexsys.marketplace.billing.domain.InvoiceRepository;
import com.nexsys.marketplace.billing.domain.InvoiceSourceType;
import com.nexsys.marketplace.billing.domain.InvoiceStatus;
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
    private final Clock clock;

    public InvoiceService(InvoiceRepository invoices, InvoiceOrderPort orders, InvoiceCalculator calculator,
                          InvoiceNumberGenerator numbers, InvoiceCreditPort credit, OutboxWriter outboxWriter,
                          TransactionTemplate transactions, Clock clock) {
        this.invoices = invoices;
        this.orders = orders;
        this.calculator = calculator;
        this.numbers = numbers;
        this.credit = credit;
        this.outboxWriter = outboxWriter;
        this.transactions = transactions;
        this.clock = clock;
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

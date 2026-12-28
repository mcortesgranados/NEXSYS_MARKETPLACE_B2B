package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.subscriptions.domain.CommitmentConsumption;
import com.nexsys.marketplace.subscriptions.domain.CommitmentConsumptionRepository;
import com.nexsys.marketplace.subscriptions.domain.Renewal;
import com.nexsys.marketplace.subscriptions.domain.RenewalCreditPort;
import com.nexsys.marketplace.subscriptions.domain.RenewalPricingPort;
import com.nexsys.marketplace.subscriptions.domain.RenewalRepository;
import com.nexsys.marketplace.subscriptions.domain.RenewalStatus;
import com.nexsys.marketplace.subscriptions.domain.Subscription;
import com.nexsys.marketplace.subscriptions.domain.SubscriptionRepository;
import com.nexsys.marketplace.subscriptions.domain.SubscriptionStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Renovaciones y compromisos (WF-36): agenda la renovacion cuando vence la suscripcion con
 * {@code auto_renew}, la cotiza con Pricing vigente, confirma el pago con cupo de credito (puerto de
 * Ordering) y al completarse extiende la vigencia y emite {@code RenewalCompleted} para que Billing
 * facture el termino completo. Un pago rechazado deja {@code FAILED -> LAPSED} sin tocar la suscripcion.
 */
@Service
public class RenewalService {

    static final String AGGREGATE_TYPE = "Renewal";
    static final int EVENT_VERSION = 1;
    /** Umbral del job renewal-due: suscripciones que vencen dentro de los proximos 30 dias. */
    public static final int RENEWAL_THRESHOLD_DAYS = 30;

    private final SubscriptionRepository subscriptions;
    private final RenewalRepository renewals;
    private final CommitmentConsumptionRepository consumptions;
    private final RenewalPricingPort pricing;
    private final RenewalCreditPort credit;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public RenewalService(SubscriptionRepository subscriptions, RenewalRepository renewals,
                          CommitmentConsumptionRepository consumptions, RenewalPricingPort pricing,
                          RenewalCreditPort credit, OutboxWriter outboxWriter, Clock clock) {
        this.subscriptions = subscriptions;
        this.renewals = renewals;
        this.consumptions = consumptions;
        this.pricing = pricing;
        this.credit = credit;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    /** Agenda (o devuelve) la renovacion de la suscripcion para {@code dueDate} (por defecto su fin). */
    @Transactional
    public RenewalResponse schedule(UUID subscriptionId, LocalDate dueDate, UUID actorId) {
        Subscription subscription = loadSubscription(subscriptionId);
        LocalDate due = dueDate == null ? subscription.getEndDate() : dueDate;
        return RenewalResponse.from(ensureScheduled(subscription, due));
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<RenewalResponse> list(UUID subscriptionId) {
        loadSubscription(subscriptionId);
        return renewals.findBySubscriptionId(subscriptionId).stream().map(RenewalResponse::from).toList();
    }

    /**
     * Job renewal-due (06:00): crea la renovacion de cada suscripcion ACTIVE con {@code auto_renew} que
     * vence dentro del umbral y emite {@code RenewalDue}. Correrlo dos veces no duplica nada.
     */
    @Transactional
    public int scheduleDue(LocalDate today, int limit) {
        int created = 0;
        for (Subscription subscription : subscriptions.findAutoRenewDue(today.plusDays(RENEWAL_THRESHOLD_DAYS))) {
            if (renewals.findBySubscriptionIdAndDueDate(subscription.getId(), subscription.getEndDate()).isEmpty()) {
                ensureScheduled(subscription, subscription.getEndDate());
                created++;
            }
        }
        return created;
    }

    /** SCHEDULED -> QUOTED con Pricing vigente; si ya esta cotizada devuelve la misma cotizacion. */
    @Transactional
    public RenewalResponse quote(UUID renewalId, UUID actorId) {
        Renewal renewal = loadRenewal(renewalId);
        if (renewal.getStatus() == RenewalStatus.QUOTED || renewal.getStatus() == RenewalStatus.PENDING_PAYMENT) {
            return RenewalResponse.from(renewal);
        }
        if (renewal.getStatus() != RenewalStatus.SCHEDULED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una renovacion SCHEDULED puede cotizarse; estado actual: " + renewal.getStatus());
        }
        Subscription subscription = loadSubscription(renewal.getSubscriptionId());
        RenewalPricingPort.Quote quote = pricing.quote(subscription.getPartnerId(), subscription.getSkuId(),
                subscription.getQuantity(), subscription.getTermMonths());
        Instant now = clock.instant();
        renewal.quote(quote.priceCalculationId(), quote.amount(), now);
        renewals.save(renewal);
        Map<String, Object> payload = basePayload(renewal);
        payload.put("amount", renewal.getAmount().toPlainString());
        payload.put("priceCalculationId", quote.priceCalculationId() == null ? null : quote.priceCalculationId().toString());
        outboxWriter.append(renewal.getTenantId(), AGGREGATE_TYPE, renewal.getId(), "RenewalQuoted", EVENT_VERSION, payload);
        return RenewalResponse.from(renewal);
    }

    /**
     * Confirma la renovacion cotizada: pide cupo (puerto de Ordering). Con cupo extiende la vigencia y
     * emite {@code RenewalCompleted} (Billing factura el termino completo, sin prorrateo); sin cupo
     * queda {@code FAILED -> LAPSED} con {@code RenewalLapsed} y la suscripcion no se toca.
     */
    @Transactional
    public RenewalResponse confirm(UUID renewalId, UUID actorId) {
        Renewal renewal = loadRenewal(renewalId);
        if (renewal.getStatus() != RenewalStatus.QUOTED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una renovacion QUOTED puede confirmarse; estado actual: " + renewal.getStatus());
        }
        Subscription subscription = loadSubscription(renewal.getSubscriptionId());
        Instant now = clock.instant();
        renewal.markPendingPayment(now);
        boolean reserved = renewal.getAmount().signum() == 0
                || credit.reserve(renewal.getTenantId(), subscription.getPartnerId(), renewal.getAmount(),
                renewal.getCurrency());
        if (!reserved) {
            renewal.fail(now);
            renewal.lapse(now);
            renewals.save(renewal);
            Map<String, Object> payload = basePayload(renewal);
            payload.put("reason", "CREDIT_LIMIT_EXCEEDED");
            outboxWriter.append(renewal.getTenantId(), AGGREGATE_TYPE, renewal.getId(), "RenewalLapsed",
                    EVENT_VERSION, payload);
            return RenewalResponse.from(renewal);
        }
        LocalDate periodStart = subscription.getEndDate();
        subscription.extendForRenewal(now);
        renewal.complete(now);
        subscriptions.save(subscription);
        renewals.save(renewal);
        recordCommitment(subscription, periodStart, subscription.getEndDate(), now);
        Map<String, Object> payload = basePayload(renewal);
        payload.put("partnerId", subscription.getPartnerId().toString());
        payload.put("endCustomerId", subscription.getEndCustomerId() == null ? null : subscription.getEndCustomerId().toString());
        payload.put("skuId", subscription.getSkuId().toString());
        payload.put("quantity", subscription.getQuantity());
        payload.put("termMonths", subscription.getTermMonths());
        payload.put("amount", renewal.getAmount().toPlainString());
        payload.put("periodStart", periodStart.toString());
        payload.put("periodEnd", subscription.getEndDate().toString());
        payload.put("unitPrice", subscription.getUnitPrice().toPlainString());
        outboxWriter.append(renewal.getTenantId(), AGGREGATE_TYPE, renewal.getId(), "RenewalCompleted",
                EVENT_VERSION, payload);
        return RenewalResponse.from(renewal);
    }

    private Renewal ensureScheduled(Subscription subscription, LocalDate due) {
        if (!subscription.isAutoRenew()) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La suscripcion tiene auto_renew=false y no genera renovacion");
        }
        if (subscription.getStatus() != SubscriptionStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion ACTIVE genera renovacion; estado actual: " + subscription.getStatus());
        }
        Optional<Renewal> existing = renewals.findBySubscriptionIdAndDueDate(subscription.getId(), due);
        if (existing.isPresent()) {
            return existing.get();
        }
        Instant now = clock.instant();
        Renewal renewal;
        try {
            renewal = renewals.saveAndFlush(Renewal.scheduled(subscription.getTenantId(), subscription.getId(), due,
                    subscription.getCurrency(), now));
        } catch (DataIntegrityViolationException duplicate) {
            return renewals.findBySubscriptionIdAndDueDate(subscription.getId(), due).orElseThrow(() -> duplicate);
        }
        Map<String, Object> payload = basePayload(renewal);
        payload.put("partnerId", subscription.getPartnerId().toString());
        outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, renewal.getId(), "RenewalDue",
                EVENT_VERSION, payload);
        return renewal;
    }

    private void recordCommitment(Subscription subscription, LocalDate from, LocalDate to, Instant now) {
        if (subscription.getTermMonths() >= 36) {
            LocalDate cursor = from;
            while (cursor.isBefore(to)) {
                LocalDate next = cursor.plusMonths(1);
                if (!consumptions.existsByPeriodStart(subscription.getId(), cursor)) {
                    BigDecimal monthly = subscription.getUnitPrice().multiply(BigDecimal.valueOf(subscription.getQuantity()));
                    consumptions.save(CommitmentConsumption.recorded(subscription.getTenantId(), subscription.getId(),
                            cursor, next, 1, subscription.getQuantity(), monthly, subscription.getCurrency(), now));
                }
                cursor = next;
            }
        } else if (!consumptions.existsByPeriodStart(subscription.getId(), from)) {
            consumptions.save(CommitmentConsumption.recorded(subscription.getTenantId(), subscription.getId(), from,
                    to, subscription.getTermMonths(), subscription.getQuantity(), subscription.termAmount(),
                    subscription.getCurrency(), now));
        }
    }

    private Map<String, Object> basePayload(Renewal renewal) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("renewalId", renewal.getId().toString());
        payload.put("subscriptionId", renewal.getSubscriptionId().toString());
        payload.put("dueDate", renewal.getDueDate().toString());
        payload.put("currency", renewal.getCurrency());
        return payload;
    }

    private Renewal loadRenewal(UUID id) {
        return renewals.findById(id).orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                "Renovacion no encontrada: " + id));
    }

    private Subscription loadSubscription(UUID id) {
        return subscriptions.findById(id).orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                "Suscripcion no encontrada: " + id));
    }
}

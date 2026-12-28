package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.domain.CommitmentConsumption;
import com.nexsys.marketplace.subscriptions.domain.CommitmentConsumptionRepository;
import com.nexsys.marketplace.subscriptions.domain.Entitlement;
import com.nexsys.marketplace.subscriptions.domain.EntitlementRepository;
import com.nexsys.marketplace.subscriptions.domain.ManufacturerProvisioningPort;
import com.nexsys.marketplace.subscriptions.domain.ProvisioningUnavailableException;
import com.nexsys.marketplace.subscriptions.domain.SeatChange;
import com.nexsys.marketplace.subscriptions.domain.SeatChangeRepository;
import com.nexsys.marketplace.subscriptions.domain.SeatProration;
import com.nexsys.marketplace.subscriptions.domain.Subscription;
import com.nexsys.marketplace.subscriptions.domain.SubscriptionRepository;
import com.nexsys.marketplace.subscriptions.domain.SubscriptionStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Casos de uso de suscripcion (WF-34, WF-35, WF-37): creacion con aprovisionamiento pedido, cambios
 * de asientos con prorrateo ACT/365, cancelacion con ventana, activacion por entitlement, revocacion y
 * el saga de aprovisionamiento con 5 intentos y backoff.
 */
@Service
public class SubscriptionService {

    static final String AGGREGATE_TYPE = "Subscription";
    static final int EVENT_VERSION = 1;

    private final SubscriptionRepository subscriptions;
    private final SeatChangeRepository seatChanges;
    private final EntitlementRepository entitlements;
    private final CommitmentConsumptionRepository consumptions;
    private final ManufacturerProvisioningPort manufacturer;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public SubscriptionService(SubscriptionRepository subscriptions, SeatChangeRepository seatChanges,
                               EntitlementRepository entitlements, CommitmentConsumptionRepository consumptions,
                               ManufacturerProvisioningPort manufacturer, OutboxWriter outboxWriter, Clock clock) {
        this.subscriptions = subscriptions;
        this.seatChanges = seatChanges;
        this.entitlements = entitlements;
        this.consumptions = consumptions;
        this.manufacturer = manufacturer;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    /** Crea la suscripcion y pide el aprovisionamiento en la misma transaccion (emite ProvisioningRequested). */
    @Transactional
    public SubscriptionResponse create(CreateSubscriptionRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        LocalDate start = request.startDate() == null ? LocalDate.now(clock) : request.startDate();
        boolean autoRenew = request.autoRenew() == null || request.autoRenew();
        Subscription subscription = Subscription.create(tenantId, request.partnerId(), request.endCustomerId(),
                request.skuId(), request.quantity(), request.termMonths(), start, autoRenew, request.currency(),
                request.unitPrice(), request.priceCalculationId(), now);
        subscription.startProvisioning(now);
        Subscription saved = subscriptions.save(subscription);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "ProvisioningRequested", EVENT_VERSION,
                provisioningPayload(saved));
        return SubscriptionResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public SubscriptionResponse get(UUID id) {
        return SubscriptionResponse.from(load(id));
    }

    @Transactional(readOnly = true)
    public EntitlementResponse getEntitlement(UUID subscriptionId) {
        load(subscriptionId);
        Entitlement entitlement = entitlements.findBySubscriptionId(subscriptionId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                        "La suscripcion no tiene entitlement recibido: " + subscriptionId));
        return EntitlementResponse.from(entitlement);
    }

    /**
     * Aplica un cambio de asientos con prorrateo ACT/365. Reintentar con el mismo {@code seatChangeId}
     * devuelve el cambio ya registrado sin duplicar asiento, prorrateo ni evento.
     */
    @Transactional
    public SeatChangeResponse changeSeats(UUID subscriptionId, ChangeSeatsRequest request, UUID actorId) {
        Subscription subscription = load(subscriptionId);
        var existing = seatChanges.findBySeatChangeId(subscriptionId, request.seatChangeId());
        if (existing.isPresent()) {
            return SeatChangeResponse.from(existing.get());
        }
        Instant now = clock.instant();
        int before = subscription.getQuantity();
        subscription.applySeatChange(request.delta(), request.effectiveDate(), now);
        BigDecimal proration = SeatProration.prorate(request.delta(), subscription.getUnitPrice(),
                request.effectiveDate(), subscription.getEndDate());
        SeatChange change = seatChanges.save(SeatChange.applied(subscription.getTenantId(), subscriptionId,
                request.seatChangeId(), request.effectiveDate(), request.delta(), before, subscription.getQuantity(),
                proration, subscription.getCurrency(), now));
        subscriptions.save(subscription);
        Map<String, Object> payload = basePayload(subscription);
        payload.put("seatChangeId", change.getSeatChangeId().toString());
        payload.put("delta", change.getDelta());
        payload.put("quantityBefore", change.getQuantityBefore());
        payload.put("quantityAfter", change.getQuantityAfter());
        payload.put("effectiveDate", change.getEffectiveDate().toString());
        payload.put("prorationAmount", change.getProrationAmount().toPlainString());
        payload.put("unitPrice", subscription.getUnitPrice().toPlainString());
        outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(), "SeatChanged",
                EVENT_VERSION, payload);
        return SeatChangeResponse.from(change);
    }

    /**
     * Cancela la suscripcion. Dentro de la ventana (hasta 30 dias antes del fin) y si queda vigencia por
     * consumir, emite SubscriptionCancelled con el importe no consumido para la nota credito de Billing.
     */
    @Transactional
    public SubscriptionResponse cancel(UUID id, CancelSubscriptionRequest request, UUID actorId) {
        Subscription subscription = load(id);
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock);
        BigDecimal unused = subscription.unusedAmount(today);
        subscription.cancel(today, request == null ? null : request.reason(), now);
        subscriptions.save(subscription);
        Map<String, Object> payload = basePayload(subscription);
        payload.put("reason", subscription.getCancellationReason() == null ? "" : subscription.getCancellationReason());
        payload.put("unusedAmount", unused.toPlainString());
        payload.put("endDate", subscription.getEndDate().toString());
        outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(),
                "SubscriptionCancelled", EVENT_VERSION, payload);
        return SubscriptionResponse.from(subscription);
    }

    /** Reintento manual desde PROVISIONING_FAILED: vuelve a PROVISIONING y reemite ProvisioningRequested. */
    @Transactional
    public SubscriptionResponse retryProvisioning(UUID id, UUID actorId) {
        Subscription subscription = load(id);
        Instant now = clock.instant();
        subscription.startProvisioning(now);
        subscriptions.save(subscription);
        outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(),
                "ProvisioningRequested", EVENT_VERSION, provisioningPayload(subscription));
        return SubscriptionResponse.from(subscription);
    }

    /** Cancela el aprovisionamiento (DRAFT, PROVISIONING o PROVISIONING_FAILED): CANCELLED sin factura. */
    @Transactional
    public SubscriptionResponse cancelProvisioning(UUID id, CancelSubscriptionRequest request, UUID actorId) {
        Subscription subscription = load(id);
        if (subscription.getStatus() == SubscriptionStatus.ACTIVE || subscription.getStatus() == SubscriptionStatus.PAST_DUE
                || subscription.getStatus() == SubscriptionStatus.SUSPENDED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La suscripcion ya esta aprovisionada; use la cancelacion con ventana");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock);
        subscription.cancel(today, request == null ? null : request.reason(), now);
        subscriptions.save(subscription);
        Map<String, Object> payload = basePayload(subscription);
        payload.put("reason", subscription.getCancellationReason() == null ? "" : subscription.getCancellationReason());
        payload.put("unusedAmount", "0.0000");
        payload.put("endDate", subscription.getEndDate().toString());
        outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(),
                "SubscriptionCancelled", EVENT_VERSION, payload);
        return SubscriptionResponse.from(subscription);
    }

    /**
     * Saga de aprovisionamiento (WF-37), invocado por el consumidor de {@code ProvisioningRequested}.
     * Si el fabricante responde, registra el entitlement y activa solo si los asientos coinciden; si no
     * responde o el entitlement no cuadra, suma un intento y al quinto deja {@code PROVISIONING_FAILED}
     * con {@code ProvisioningFailed} (Billing no factura durante PROVISIONING).
     */
    @Transactional
    public void handleProvisioningRequested(UUID subscriptionId) {
        Subscription subscription = load(subscriptionId);
        if (subscription.getStatus() != SubscriptionStatus.PROVISIONING) {
            return;
        }
        Instant now = clock.instant();
        try {
            ManufacturerProvisioningPort.ProvisioningResult result = manufacturer.requestProvisioning(
                    new ManufacturerProvisioningPort.ProvisioningRequest(subscription.getTenantId(), subscription.getId(),
                            subscription.getSkuId(), subscription.getQuantity(), subscription.getTermMonths()));
            subscription.assignManufacturerSubscription(result.manufacturerSubscriptionId(), now);
            Entitlement entitlement = entitlements.findBySubscriptionId(subscriptionId).orElse(null);
            if (entitlement == null) {
                entitlement = entitlements.saveAndFlush(Entitlement.received(subscription.getTenantId(), subscriptionId,
                        result.manufacturerEntitlementId(), result.seats(), result.expiresAt(), now));
            }
            activateInternal(subscription, entitlement, now);
        } catch (ProvisioningUnavailableException unavailable) {
            registerProvisioningFailure(subscription, unavailable.getMessage(), now);
        } catch (DomainException rejected) {
            if (rejected.errorCode() == ErrorCode.ENTITLEMENT_MISMATCH || rejected.errorCode() == ErrorCode.ENTITLEMENT_MISSING) {
                registerProvisioningFailure(subscription, rejected.getMessage(), now);
            } else {
                throw rejected;
            }
        }
    }

    /**
     * Activacion explicita (WF-35): exige entitlement recibido con los mismos asientos. Responde 409
     * ENTITLEMENT_MISSING o ENTITLEMENT_MISMATCH; si ya esta ACTIVE devuelve la suscripcion.
     */
    @Transactional
    public SubscriptionResponse activateSubscription(UUID id, UUID actorId) {
        Subscription subscription = load(id);
        if (subscription.getStatus() == SubscriptionStatus.ACTIVE) {
            return SubscriptionResponse.from(subscription);
        }
        if (subscription.getStatus() != SubscriptionStatus.PROVISIONING) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion en PROVISIONING puede activarse; estado actual: " + subscription.getStatus());
        }
        Entitlement entitlement = entitlements.findBySubscriptionId(id)
                .orElseThrow(() -> new DomainException(ErrorCode.ENTITLEMENT_MISSING,
                        "La suscripcion no tiene entitlement recibido del fabricante"));
        activateInternal(subscription, entitlement, clock.instant());
        return SubscriptionResponse.from(subscription);
    }

    /** El fabricante revoco el entitlement: entitlement REVOKED y suscripcion SUSPENDED con motivo. */
    @Transactional
    public SubscriptionResponse revokeEntitlement(UUID subscriptionId, String reason, UUID actorId) {
        Subscription subscription = load(subscriptionId);
        Entitlement entitlement = entitlements.findBySubscriptionId(subscriptionId)
                .orElseThrow(() -> new DomainException(ErrorCode.ENTITLEMENT_MISSING,
                        "La suscripcion no tiene entitlement que revocar"));
        Instant now = clock.instant();
        String motivo = reason == null || reason.isBlank() ? "ENTITLEMENT_REVOKED" : reason;
        entitlement.revoke(now);
        entitlements.save(entitlement);
        subscription.suspend(motivo, now);
        subscriptions.save(subscription);
        Map<String, Object> payload = basePayload(subscription);
        payload.put("reason", motivo);
        payload.put("status", subscription.getStatus().name());
        outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(), "EntitlementRevoked",
                EVENT_VERSION, payload);
        return SubscriptionResponse.from(subscription);
    }

    /** Reemite ProvisioningRequested para las suscripciones en PROVISIONING cuyo backoff ya vencio. */
    @Transactional
    public int reemitDueProvisioning(int limit) {
        Instant now = clock.instant();
        int reemitted = 0;
        for (Subscription subscription : subscriptions.findProvisioningDue(now, limit)) {
            subscription.clearNextProvisioningAttempt(now);
            subscriptions.save(subscription);
            outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(),
                    "ProvisioningRequested", EVENT_VERSION, provisioningPayload(subscription));
            reemitted++;
        }
        return reemitted;
    }

    private void activateInternal(Subscription subscription, Entitlement entitlement, Instant now) {
        if (!entitlement.matches(subscription.getQuantity())) {
            throw new DomainException(ErrorCode.ENTITLEMENT_MISMATCH,
                    "El entitlement tiene " + entitlement.getSeats() + " asientos y la suscripcion "
                            + subscription.getQuantity());
        }
        subscription.activate(now);
        entitlement.activate(now);
        entitlements.save(entitlement);
        subscriptions.save(subscription);
        outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(),
                "SubscriptionActivated", EVENT_VERSION, activatedPayload(subscription));
        recordCommitment(subscription, subscription.getStartDate(), subscription.getEndDate(), now);
    }

    private void registerProvisioningFailure(Subscription subscription, String reason, Instant now) {
        boolean failed = subscription.registerProvisioningFailure(reason, now);
        subscriptions.save(subscription);
        if (failed) {
            Map<String, Object> payload = basePayload(subscription);
            payload.put("attempts", subscription.getProvisioningAttempts());
            payload.put("reason", subscription.getLastProvisioningError() == null ? "" : subscription.getLastProvisioningError());
            outboxWriter.append(subscription.getTenantId(), AGGREGATE_TYPE, subscription.getId(),
                    "ProvisioningFailed", EVENT_VERSION, payload);
        }
    }

    /** Compromiso trienal: una fila mensual por mes de vigencia; otro plazo: una fila por termino. */
    private void recordCommitment(Subscription subscription, LocalDate from, LocalDate to, Instant now) {
        boolean triennial = subscription.getTermMonths() >= 36;
        if (triennial) {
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

    private Map<String, Object> basePayload(Subscription subscription) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("subscriptionId", subscription.getId().toString());
        payload.put("partnerId", subscription.getPartnerId().toString());
        payload.put("endCustomerId", subscription.getEndCustomerId() == null ? null : subscription.getEndCustomerId().toString());
        payload.put("skuId", subscription.getSkuId().toString());
        payload.put("quantity", subscription.getQuantity());
        payload.put("termMonths", subscription.getTermMonths());
        payload.put("unitPrice", subscription.getUnitPrice().toPlainString());
        payload.put("currency", subscription.getCurrency());
        payload.put("startDate", subscription.getStartDate().toString());
        payload.put("endDate", subscription.getEndDate().toString());
        return payload;
    }

    private Map<String, Object> provisioningPayload(Subscription subscription) {
        Map<String, Object> payload = basePayload(subscription);
        payload.put("attempt", subscription.getProvisioningAttempts() + 1);
        return payload;
    }

    private Map<String, Object> activatedPayload(Subscription subscription) {
        Map<String, Object> payload = basePayload(subscription);
        payload.put("manufacturerSubscriptionId", subscription.getManufacturerSubscriptionId());
        payload.put("termAmount", subscription.termAmount().toPlainString());
        payload.put("status", subscription.getStatus().name());
        return payload;
    }

    private Subscription load(UUID id) {
        return subscriptions.findById(id).orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                "Suscripcion no encontrada: " + id));
    }
}

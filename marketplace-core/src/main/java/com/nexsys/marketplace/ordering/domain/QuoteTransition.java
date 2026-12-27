package com.nexsys.marketplace.ordering.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Transicion de estado de una cotizacion (WF-24): libro append-only (la base impide UPDATE y DELETE). */
@Entity
@Table(name = "quote_transition")
public class QuoteTransition {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "quote_id", nullable = false, updatable = false)
    private UUID quoteId;

    @Column(name = "from_status", length = 24, updatable = false)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 24, updatable = false)
    private String toStatus;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(length = 300, updatable = false)
    private String reason;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected QuoteTransition() {
    }

    public static QuoteTransition record(UUID tenantId, UUID quoteId, String fromStatus, String toStatus, UUID actorId,
                                         String reason, Instant now) {
        QuoteTransition transition = new QuoteTransition();
        transition.id = UUID.randomUUID();
        transition.tenantId = tenantId;
        transition.quoteId = quoteId;
        transition.fromStatus = fromStatus;
        transition.toStatus = toStatus;
        transition.actorId = actorId;
        transition.reason = reason;
        transition.occurredAt = now;
        return transition;
    }

    public UUID getId() {
        return id;
    }

    public String getFromStatus() {
        return fromStatus;
    }

    public String getToStatus() {
        return toStatus;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getReason() {
        return reason;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}

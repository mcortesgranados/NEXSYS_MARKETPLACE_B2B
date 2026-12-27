package com.nexsys.marketplace.ordering.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Decision de aprobacion de una version de cotizacion (WF-24): una sola por version (indice unico parcial). */
@Entity
@Table(name = "quote_approval")
public class QuoteApproval {

    public enum Decision {
        APPROVED,
        REJECTED
    }

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "quote_id", nullable = false, updatable = false)
    private UUID quoteId;

    @Column(name = "version_id", nullable = false, updatable = false)
    private UUID versionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, updatable = false)
    private Decision decision;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(length = 300, updatable = false)
    private String reason;

    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;

    protected QuoteApproval() {
    }

    public static QuoteApproval decide(UUID tenantId, UUID quoteId, UUID versionId, Decision decision, UUID actorId,
                                       String reason, Instant now) {
        QuoteApproval approval = new QuoteApproval();
        approval.id = UUID.randomUUID();
        approval.tenantId = tenantId;
        approval.quoteId = quoteId;
        approval.versionId = versionId;
        approval.decision = decision;
        approval.actorId = actorId;
        approval.reason = reason;
        approval.decidedAt = now;
        return approval;
    }

    public UUID getId() {
        return id;
    }

    public UUID getVersionId() {
        return versionId;
    }

    public Decision getDecision() {
        return decision;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}

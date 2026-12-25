package com.nexsys.marketplace.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Cabeza de la cadena de auditoria de un tenant (WF-14): {@code lastSequence} y {@code lastHash} del
 * ultimo evento encadenado. Se lee con bloqueo pesimista ({@code SELECT ... FOR UPDATE}) dentro de la
 * transaccion del append, de modo que dos eventos concurrentes del mismo tenant se serializan y la
 * secuencia no tiene huecos. El trigger {@code trg_audit_chain_head_monotonic} de V8_2 impide rebobinar.
 */
@Entity
@Table(name = "audit_chain_head")
public class AuditChainHead {

    @Id
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "last_sequence", nullable = false)
    private long lastSequence;

    @Column(name = "last_hash", length = 64)
    private String lastHash;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AuditChainHead() {
        // Requerido por JPA.
    }

    private AuditChainHead(UUID tenantId) {
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.lastSequence = 0L;
        this.lastHash = null;
        this.updatedAt = Instant.now();
    }

    /** Cabeza vacia: secuencia 0 y sin hash previo (primer evento del tenant). */
    public static AuditChainHead start(UUID tenantId) {
        return new AuditChainHead(tenantId);
    }

    /** Avanza la cabeza al evento recien encadenado; solo hacia delante. */
    public void advance(long sequence, String hash) {
        if (sequence <= lastSequence) {
            throw new IllegalStateException("La cabeza de auditoria no puede retroceder");
        }
        this.lastSequence = sequence;
        this.lastHash = hash;
        this.updatedAt = Instant.now();
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public long getLastSequence() {
        return lastSequence;
    }

    public String getLastHash() {
        return lastHash;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

package com.nexsys.marketplace.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Evento de auditoria append-only (trigger en V2 rechaza UPDATE/DELETE). Pertenece a la cadena de hash
 * por tenant: {@code sequence} es consecutiva por tenant y {@code previousHash} enlaza con el evento
 * anterior. El calculo de la cadena y la verificacion se implementan en WF-14; aqui esta el registro.
 */
@Entity
@Table(name = "audit_event")
public class AuditEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(nullable = false, length = 100)
    private String action;

    @Column(name = "resource_type", nullable = false, length = 80)
    private String resourceType;

    @Column(name = "resource_id")
    private UUID resourceId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_json")
    private String beforeJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_json")
    private String afterJson;

    @Column(length = 64)
    private String ip;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "sequence")
    private Long sequence;

    @Column(length = 64)
    private String hash;

    @Column(name = "previous_hash", length = 64)
    private String previousHash;

    @Column(name = "before_hash", length = 64)
    private String beforeHash;

    @Column(name = "after_hash", length = 64)
    private String afterHash;

    protected AuditEvent() {
    }

    private AuditEvent(Builder builder) {
        this.id = Objects.requireNonNull(builder.id, "id");
        this.tenantId = builder.tenantId;
        this.actorId = builder.actorId;
        this.action = Objects.requireNonNull(builder.action, "action");
        this.resourceType = Objects.requireNonNull(builder.resourceType, "resourceType");
        this.resourceId = builder.resourceId;
        this.beforeJson = builder.beforeJson;
        this.afterJson = builder.afterJson;
        this.ip = builder.ip;
        this.correlationId = builder.correlationId;
        this.occurredAt = Objects.requireNonNull(builder.occurredAt, "occurredAt");
        this.sequence = builder.sequence;
        this.hash = builder.hash;
        this.previousHash = builder.previousHash;
        this.beforeHash = builder.beforeHash;
        this.afterHash = builder.afterHash;
    }

    public static Builder builder(UUID id, String action, String resourceType, Instant occurredAt) {
        return new Builder(id, action, resourceType, occurredAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getAction() {
        return action;
    }

    public String getResourceType() {
        return resourceType;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public String getBeforeJson() {
        return beforeJson;
    }

    public String getAfterJson() {
        return afterJson;
    }

    public String getIp() {
        return ip;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Long getSequence() {
        return sequence;
    }

    public String getHash() {
        return hash;
    }

    public String getPreviousHash() {
        return previousHash;
    }

    public String getBeforeHash() {
        return beforeHash;
    }

    public String getAfterHash() {
        return afterHash;
    }

    public static final class Builder {
        private final UUID id;
        private final String action;
        private final String resourceType;
        private final Instant occurredAt;
        private UUID tenantId;
        private UUID actorId;
        private UUID resourceId;
        private String beforeJson;
        private String afterJson;
        private String ip;
        private String correlationId;
        private Long sequence;
        private String hash;
        private String previousHash;
        private String beforeHash;
        private String afterHash;

        private Builder(UUID id, String action, String resourceType, Instant occurredAt) {
            this.id = id;
            this.action = action;
            this.resourceType = resourceType;
            this.occurredAt = occurredAt;
        }

        public Builder tenantId(UUID tenantId) {
            this.tenantId = tenantId;
            return this;
        }

        public Builder actorId(UUID actorId) {
            this.actorId = actorId;
            return this;
        }

        public Builder resourceId(UUID resourceId) {
            this.resourceId = resourceId;
            return this;
        }

        public Builder beforeJson(String beforeJson) {
            this.beforeJson = beforeJson;
            return this;
        }

        public Builder afterJson(String afterJson) {
            this.afterJson = afterJson;
            return this;
        }

        public Builder ip(String ip) {
            this.ip = ip;
            return this;
        }

        public Builder correlationId(String correlationId) {
            this.correlationId = correlationId;
            return this;
        }

        /** Posicion del evento en la cadena del tenant (1, 2, 3...). */
        public Builder sequence(long sequence) {
            this.sequence = sequence;
            return this;
        }

        public Builder hash(String hash) {
            this.hash = hash;
            return this;
        }

        public Builder previousHash(String previousHash) {
            this.previousHash = previousHash;
            return this;
        }

        public Builder beforeHash(String beforeHash) {
            this.beforeHash = beforeHash;
            return this;
        }

        public Builder afterHash(String afterHash) {
            this.afterHash = afterHash;
            return this;
        }

        public AuditEvent build() {
            return new AuditEvent(this);
        }
    }
}

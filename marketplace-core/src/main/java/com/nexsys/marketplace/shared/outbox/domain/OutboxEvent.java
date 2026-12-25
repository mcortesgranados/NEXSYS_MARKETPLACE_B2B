package com.nexsys.marketplace.shared.outbox.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Evento de dominio persistido en la misma transaccion que el cambio de estado (transactional outbox).
 * {@code tenantId} solo es nulo en eventos de plataforma (por ejemplo, alta de un tenant).
 */
@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "aggregate_type", nullable = false, length = 80)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    /** Version del evento dentro del agregado (1, 2, 3...); ordena la publicacion y descarta proyecciones viejas. */
    @Column(name = "aggregate_version", nullable = false)
    private int aggregateVersion;

    /** Correlation id de la peticion o evento que origino el hecho (mismo valor en toda la cadena causal). */
    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    /** {@code eventId} del evento que causo el comando; nulo cuando la peticion es la raiz de la cadena. */
    @Column(name = "causation_id")
    private UUID causationId;

    @Column(name = "event_type", nullable = false, length = 120)
    private String eventType;

    @Column(name = "event_version", nullable = false)
    private int eventVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String payload;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private OutboxStatus status;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 2000)
    private String lastError;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected OutboxEvent() {
    }

    private OutboxEvent(UUID id, UUID tenantId, String aggregateType, UUID aggregateId, int aggregateVersion,
                        String correlationId, UUID causationId, String eventType, int eventVersion, String payload,
                        Instant occurredAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = tenantId;
        this.aggregateType = Objects.requireNonNull(aggregateType, "aggregateType");
        this.aggregateId = Objects.requireNonNull(aggregateId, "aggregateId");
        if (aggregateVersion < 1) {
            throw new IllegalArgumentException("aggregateVersion debe ser >= 1");
        }
        this.aggregateVersion = aggregateVersion;
        this.correlationId = correlationId;
        this.causationId = causationId;
        this.eventType = Objects.requireNonNull(eventType, "eventType");
        this.eventVersion = eventVersion;
        this.payload = Objects.requireNonNull(payload, "payload");
        this.occurredAt = Objects.requireNonNull(occurredAt, "occurredAt");
        this.createdAt = occurredAt;
        this.status = OutboxStatus.PENDING;
        this.retryCount = 0;
    }

    public static OutboxEvent pending(UUID id, UUID tenantId, String aggregateType, UUID aggregateId,
                                      int aggregateVersion, String correlationId, UUID causationId,
                                      String eventType, int eventVersion, String payload, Instant occurredAt) {
        return new OutboxEvent(id, tenantId, aggregateType, aggregateId, aggregateVersion, correlationId,
                causationId, eventType, eventVersion, payload, occurredAt);
    }

    /**
     * Replay manual de un evento en {@code FAILED} (WF-30): vuelve a {@code PENDING} conservando el
     * mismo {@code eventId}, con los intentos a cero y disponible para el siguiente reclamo del relay.
     * Cualquier otro estado es una transicion ilegal.
     */
    public void replay(Instant now) {
        Objects.requireNonNull(now, "now");
        if (status != OutboxStatus.FAILED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo se pueden reproducir eventos de outbox en estado FAILED; estado actual: " + status);
        }
        this.status = OutboxStatus.PENDING;
        this.retryCount = 0;
        this.nextAttemptAt = now;
        this.lastError = null;
        this.lockedUntil = null;
        this.publishedAt = null;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public int getAggregateVersion() {
        return aggregateVersion;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public UUID getCausationId() {
        return causationId;
    }

    public String getEventType() {
        return eventType;
    }

    public int getEventVersion() {
        return eventVersion;
    }

    public String getPayload() {
        return payload;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

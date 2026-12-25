package com.nexsys.marketplace.shared.inbox.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Registro de deduplicacion del consumidor (inbox). La clave (consumer, messageId) se inserta en la
 * misma transaccion que el efecto: si la insercion choca, el mensaje ya se proceso y se confirma sin
 * volver a aplicar el efecto.
 */
@Entity
@Table(name = "inbox_message")
public class InboxMessage {

    @EmbeddedId
    private InboxMessageId id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private InboxStatus status;

    @Column(name = "error", length = 2000)
    private String error;

    protected InboxMessage() {
    }

    private InboxMessage(InboxMessageId id, UUID tenantId, Instant processedAt, InboxStatus status, String error) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = tenantId;
        this.processedAt = Objects.requireNonNull(processedAt, "processedAt");
        this.status = Objects.requireNonNull(status, "status");
        this.error = error;
    }

    public static InboxMessage processed(String consumer, UUID messageId, UUID tenantId, Instant processedAt) {
        return new InboxMessage(new InboxMessageId(consumer, messageId), tenantId, processedAt, InboxStatus.PROCESSED, null);
    }

    public static InboxMessage failed(String consumer, UUID messageId, UUID tenantId, Instant processedAt, String error) {
        return new InboxMessage(new InboxMessageId(consumer, messageId), tenantId, processedAt, InboxStatus.FAILED, error);
    }

    public InboxMessageId getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public InboxStatus getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }
}

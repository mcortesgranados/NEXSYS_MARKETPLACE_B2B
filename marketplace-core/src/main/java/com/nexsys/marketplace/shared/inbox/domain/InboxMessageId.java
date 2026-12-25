package com.nexsys.marketplace.shared.inbox.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Clave del inbox: un mensaje (messageId) se procesa una sola vez por consumidor. */
@Embeddable
public class InboxMessageId implements Serializable {

    @Column(name = "consumer", nullable = false, length = 120)
    private String consumer;

    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    protected InboxMessageId() {
    }

    public InboxMessageId(String consumer, UUID messageId) {
        this.consumer = Objects.requireNonNull(consumer, "consumer");
        this.messageId = Objects.requireNonNull(messageId, "messageId");
    }

    public String getConsumer() {
        return consumer;
    }

    public UUID getMessageId() {
        return messageId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof InboxMessageId that)) {
            return false;
        }
        return consumer.equals(that.consumer) && messageId.equals(that.messageId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(consumer, messageId);
    }
}

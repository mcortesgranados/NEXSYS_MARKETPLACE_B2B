package com.nexsys.marketplace.shared.inbox.domain;

public interface InboxRepository {

    InboxMessage save(InboxMessage message);

    boolean exists(InboxMessageId id);

    /**
     * Inserta el registro de deduplicacion con {@code INSERT ... ON CONFLICT DO NOTHING} y devuelve
     * {@code true} solo si esta llamada inserto la fila. Debe ejecutarse en la misma transaccion que el
     * efecto del manejador: si devuelve {@code false}, el mensaje ya se habia procesado (o derivado a DLQ).
     */
    boolean insertIfAbsent(InboxMessage message);
}

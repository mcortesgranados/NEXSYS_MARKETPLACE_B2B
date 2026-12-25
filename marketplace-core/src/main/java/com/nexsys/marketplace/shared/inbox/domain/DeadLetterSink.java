package com.nexsys.marketplace.shared.inbox.domain;

/**
 * Puerto de salida de la DLQ (WF-30). El adaptador por defecto registra el mensaje en el log; WF-40
 * añade la persistencia durable ({@code dlq_record}) y la publicación en el topico {@code .dlq}.
 */
public interface DeadLetterSink {

    void deadLetter(DeadLetter letter);
}

package com.nexsys.marketplace.shared.inbox.infra;

import com.nexsys.marketplace.shared.inbox.domain.DeadLetter;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adaptador por defecto de la DLQ (WF-30): deja evidencia en el log (nivel ERROR) con el mensaje y el
 * error. La persistencia durable y la publicacion al topico {@code .dlq} llegan con WF-40.
 */
public class LoggingDeadLetterSink implements DeadLetterSink {

    private static final Logger log = LoggerFactory.getLogger(LoggingDeadLetterSink.class);

    @Override
    public void deadLetter(DeadLetter letter) {
        log.error("inbox-dlq consumer={} messageId={} tenantId={} eventType={} eventVersion={} topic={} error={}",
                letter.consumer(), letter.messageId(), letter.tenantId(), letter.eventType(),
                letter.eventVersion(), letter.originalTopic(), letter.error());
    }
}

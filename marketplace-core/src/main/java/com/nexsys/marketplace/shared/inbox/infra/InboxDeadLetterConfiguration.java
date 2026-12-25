package com.nexsys.marketplace.shared.inbox.infra;

import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Selecciona el sumidero de DLQ por propiedad: {@code nexsys.inbox.dead-letter=logging} (por defecto)
 * o {@code kafka} (pendiente de WF-40). Las pruebas inyectan su propio bean con valor {@code recording}.
 */
@Configuration
public class InboxDeadLetterConfiguration {

    @Bean
    @ConditionalOnProperty(name = "nexsys.inbox.dead-letter", havingValue = "logging", matchIfMissing = true)
    public DeadLetterSink loggingDeadLetterSink() {
        return new LoggingDeadLetterSink();
    }
}

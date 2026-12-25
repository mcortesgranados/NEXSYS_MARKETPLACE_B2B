package com.nexsys.marketplace.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Sustituye los adaptadores por defecto de publicacion y DLQ por grabadores en memoria. Se usa junto
 * a {@code @TestPropertySource(properties = {"nexsys.outbox.publisher=recording",
 * "nexsys.inbox.dead-letter=recording"})}.
 */
@TestConfiguration
public class RecordingOutboxConfiguration {

    @Bean
    public RecordingEventPublisher recordingEventPublisher() {
        return new RecordingEventPublisher();
    }

    @Bean
    public RecordingDeadLetterSink recordingDeadLetterSink() {
        return new RecordingDeadLetterSink();
    }
}

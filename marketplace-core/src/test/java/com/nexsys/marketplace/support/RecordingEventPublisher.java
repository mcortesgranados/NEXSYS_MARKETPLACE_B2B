package com.nexsys.marketplace.support;

import com.nexsys.marketplace.integration.domain.EventPublisher;
import com.nexsys.marketplace.shared.events.EventEnvelope;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/** Publicador de pruebas (WF-30): graba los eventos entregados y permite forzar fallos del broker. */
public class RecordingEventPublisher implements EventPublisher {

    private final List<EventEnvelope> published = new CopyOnWriteArrayList<>();
    private final AtomicReference<RuntimeException> failure = new AtomicReference<>();

    @Override
    public void publish(EventEnvelope envelope) {
        RuntimeException current = failure.get();
        if (current != null) {
            throw current;
        }
        published.add(envelope);
    }

    public void failWith(String message) {
        failure.set(new IllegalStateException(message));
    }

    public void succeed() {
        failure.set(null);
    }

    public List<EventEnvelope> published() {
        return List.copyOf(published);
    }

    public void reset() {
        published.clear();
        failure.set(null);
    }
}

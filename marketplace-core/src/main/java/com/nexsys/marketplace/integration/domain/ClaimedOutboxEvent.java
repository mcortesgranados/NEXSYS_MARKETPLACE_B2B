package com.nexsys.marketplace.integration.domain;

import com.nexsys.marketplace.shared.events.EventEnvelope;

import java.time.Instant;

/** Evento reclamado por el relay: sobre a publicar y datos del reclamo (intentos y lock vigente). */
public record ClaimedOutboxEvent(EventEnvelope envelope, int retryCount, Instant lockedUntil) {
}

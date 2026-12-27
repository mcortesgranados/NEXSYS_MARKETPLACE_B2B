package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** WF-24: maquina de estados de la cotizacion (transiciones validas y prohibidas, vigencia). */
class QuoteLifecycleTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");
    private static final Instant VALID = NOW.plus(2, ChronoUnit.DAYS);
    private static final Instant PAST = NOW.minus(1, ChronoUnit.SECONDS);

    private Quote draft() {
        return Quote.create(UUID.randomUUID(), 1, UUID.randomUUID(), null, "COP", UUID.randomUUID(), NOW);
    }

    private void toSent(Quote quote) {
        quote.requestApproval();
        quote.approve();
        quote.send();
    }

    @Test
    void recorre_el_camino_feliz_hasta_aceptada_y_convertida() {
        Quote quote = draft();
        quote.requestApproval();
        assertEquals(QuoteStatus.PENDING_APPROVAL, quote.getStatus());
        quote.approve();
        assertEquals(QuoteStatus.APPROVED, quote.getStatus());
        quote.send();
        assertEquals(QuoteStatus.SENT, quote.getStatus());
        quote.accept(VALID, NOW);
        assertEquals(QuoteStatus.ACCEPTED, quote.getStatus());
        quote.markConverted();
        assertEquals(QuoteStatus.CONVERTED, quote.getStatus());
    }

    @Test
    void salta_estados_prohibidos_con_409_ilegal() {
        Quote quote = draft();
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, quote::approve);
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, quote::send);
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, () -> quote.accept(VALID, NOW));
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, quote::markConverted);
        quote.requestApproval();
        quote.approve();
        quote.send();
        // SENT -> CONVERTED directo no existe; el estado no cambia.
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, quote::markConverted);
        assertEquals(QuoteStatus.SENT, quote.getStatus());
    }

    @Test
    void aceptar_con_vigencia_vencida_es_409_quote_expired_sin_cambiar_estado() {
        Quote quote = draft();
        toSent(quote);
        assertCode(ErrorCode.QUOTE_EXPIRED, () -> quote.accept(PAST, NOW));
        assertEquals(QuoteStatus.SENT, quote.getStatus());
        // Justo en el limite (now == validUntil) tambien esta vencida.
        assertCode(ErrorCode.QUOTE_EXPIRED, () -> quote.accept(NOW, NOW));
        assertEquals(QuoteStatus.SENT, quote.getStatus());
    }

    @Test
    void cancelar_no_aplica_a_aceptada_convertida_ni_cancelada() {
        Quote accepted = draft();
        toSent(accepted);
        accepted.accept(VALID, NOW);
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, accepted::cancel);
        accepted.markConverted();
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, accepted::cancel);
        Quote sent = draft();
        toSent(sent);
        sent.cancel();
        assertEquals(QuoteStatus.CANCELLED, sent.getStatus());
        assertCode(ErrorCode.ILLEGAL_STATE_TRANSITION, sent::cancel);
    }

    @Test
    void expirar_es_idempotente_y_solo_aplica_a_cotizaciones_vivas() {
        Quote quote = draft();
        quote.requestApproval();
        assertFalse(quote.expireIfDue(VALID, NOW));
        assertEquals(QuoteStatus.PENDING_APPROVAL, quote.getStatus());
        assertTrue(quote.expireIfDue(PAST, NOW));
        assertEquals(QuoteStatus.EXPIRED, quote.getStatus());
        assertFalse(quote.expireIfDue(PAST, NOW));
        Quote rejected = draft();
        rejected.requestApproval();
        rejected.reject();
        assertFalse(rejected.expireIfDue(PAST, NOW));
        assertEquals(QuoteStatus.REJECTED, rejected.getStatus());
    }

    private void assertCode(ErrorCode expected, Runnable action) {
        DomainException error = assertThrows(DomainException.class, action::run);
        assertEquals(expected, error.errorCode());
    }
}

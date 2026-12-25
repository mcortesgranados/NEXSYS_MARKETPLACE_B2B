package com.nexsys.marketplace.shared.api;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;

import java.util.UUID;

/**
 * Actor de la solicitud para el historial de estados. Mientras WF-12 (JWT) no exista, la API acepta la
 * cabecera {@value #HEADER} con un UUID; sin cabecera se registra {@link #SYSTEM}. Cuando exista
 * autenticacion, el actor saldra del claim {@code sub} y esta cabecera dejara de leerse.
 */
public final class ActorId {

    public static final String HEADER = "X-Actor-Id";
    public static final UUID SYSTEM = new UUID(0L, 0L);

    private ActorId() {
    }

    public static UUID fromHeader(String raw) {
        if (raw == null || raw.isBlank()) {
            return SYSTEM;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException invalid) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cabecera X-Actor-Id debe ser un UUID valido");
        }
    }
}

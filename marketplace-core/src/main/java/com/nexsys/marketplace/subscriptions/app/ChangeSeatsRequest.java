package com.nexsys.marketplace.subscriptions.app;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Cambio de asientos (WF-34). {@code seatChangeId} es la clave de idempotencia de negocio: reintentar
 * con el mismo id no duplica el asiento, el prorrateo ni el documento.
 */
public record ChangeSeatsRequest(
        @NotNull UUID seatChangeId,
        int delta,
        @NotNull LocalDate effectiveDate
) {
}

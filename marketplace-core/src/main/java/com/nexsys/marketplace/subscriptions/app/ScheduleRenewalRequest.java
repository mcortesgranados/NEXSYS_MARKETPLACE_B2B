package com.nexsys.marketplace.subscriptions.app;

import java.time.LocalDate;

/** Agenda de renovacion (WF-36); {@code dueDate} nulo usa el fin de la vigencia de la suscripcion. */
public record ScheduleRenewalRequest(LocalDate dueDate) {
}

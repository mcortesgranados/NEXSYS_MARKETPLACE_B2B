package com.nexsys.marketplace.ordering.domain;

/**
 * Estado de reserva de una linea de orden. {@code OPEN} al crear; {@code HELD}/{@code CONFIRMED}
 * cuando existe una reserva de inventario; {@code BACKORDER} cuando no hay disponibilidad pero el
 * backorder fue autorizado; {@code RELEASED} cuando la orden se cancela y la reserva se libera.
 */
public enum LineStatus {
    OPEN,
    HELD,
    CONFIRMED,
    BACKORDER,
    RELEASED
}

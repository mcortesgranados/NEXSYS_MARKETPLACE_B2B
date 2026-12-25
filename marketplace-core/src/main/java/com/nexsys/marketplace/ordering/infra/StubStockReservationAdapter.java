package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.StockReservationPort;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * STUB TEMPORAL de reserva de inventario. E6/E7 (reserva por {@code UPDATE} condicional + {@code CHECK}
 * + indice unico parcial de reserva activa) reemplaza este adaptador; hasta entonces devuelve una
 * reserva sintetica para cada linea, de modo que {@code SalesOrder.confirm} pueda exigir y registrar
 * la reserva sin inventar disponibilidad real. La liberacion es no-op idempotente.
 */
@Component
public class StubStockReservationAdapter implements StockReservationPort {

    @Override
    public Optional<UUID> reserve(UUID tenantId, UUID orderLineId, UUID skuId, int quantity) {
        return Optional.of(UUID.randomUUID());
    }

    @Override
    public void release(UUID tenantId, UUID reservationId) {
        // Sin inventario real todavia: la liberacion se registra en el outbox (InventoryReleased).
    }
}

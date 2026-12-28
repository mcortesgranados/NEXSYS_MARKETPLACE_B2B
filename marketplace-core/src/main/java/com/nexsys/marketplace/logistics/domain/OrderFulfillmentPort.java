package com.nexsys.marketplace.logistics.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de lectura y efecto minimo sobre Ordering (WF-38/WF-39). Lo implementa un adaptador en
 * {@code logistics.api} sobre {@code ordering.api.OrderFulfillmentFacade}: el dominio de logistica no
 * conoce el de orden.
 */
public interface OrderFulfillmentPort {

    Optional<OrderSnapshot> findOrder(UUID orderId);

    /** Orden a la que pertenece una linea (el RMA se pide por {@code orderLineId}). */
    Optional<OrderSnapshot> findOrderByLineId(UUID orderLineId);

    /** Pasa la orden a {@code RETURNED} cuando el RMA devolvio todo lo entregado. */
    void markReturned(UUID orderId, UUID actorId, String reason);

    record OrderSnapshot(UUID id, String status, List<LineSnapshot> lines) {

        public Optional<LineSnapshot> line(UUID orderLineId) {
            return lines.stream().filter(line -> line.id().equals(orderLineId)).findFirst();
        }

        /** Unidades entregadas en toda la orden. */
        public int deliveredTotal() {
            return lines.stream().mapToInt(LineSnapshot::deliveredQuantity).sum();
        }
    }

    record LineSnapshot(UUID id, UUID skuId, int quantity, int deliveredQuantity, UUID reservationId,
                        String lineStatus) {
    }
}

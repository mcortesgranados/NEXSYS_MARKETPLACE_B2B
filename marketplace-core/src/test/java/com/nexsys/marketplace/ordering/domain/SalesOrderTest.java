package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Maquina de estados del agregado SalesOrder (WF-26) con JUnit puro: sin Spring, sin base, sin HTTP.
 * Cubre el camino feliz, las transiciones ilegales y las guardas de credito y reserva.
 */
class SalesOrderTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();
    private static final UUID OTHER_ACTOR = UUID.randomUUID();
    private static final UUID SKU = UUID.randomUUID();

    @Test
    void crear_deja_borrador_con_totales_congelados_y_primera_fila_de_historial() {
        SalesOrder order = crear();

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.DRAFT);
        assertThat(order.getCreditStatus()).isEqualTo(CreditStatus.PENDING);
        assertThat(order.getSubtotal()).isEqualByComparingTo("8500000.0000");
        assertThat(order.getDiscountTotal()).isEqualByComparingTo("510000.0000");
        assertThat(order.getTaxTotal()).isEqualByComparingTo("0.0000");
        assertThat(order.getTotal()).isEqualByComparingTo("7990000.0000");
        assertThat(order.getLines()).hasSize(1);
        assertThat(order.getLines().get(0).getStatus()).isEqualTo(LineStatus.OPEN);
        assertThat(order.getHistory()).hasSize(1);
        assertThat(order.getHistory().get(0).getFromStatus()).isNull();
        assertThat(order.getHistory().get(0).getToStatus()).isEqualTo(SalesOrderStatus.DRAFT);
        assertThat(order.getHistory().get(0).getActorId()).isEqualTo(ACTOR);
    }

    @Test
    void una_orden_sin_lineas_se_rechaza() {
        assertThatThrownBy(() -> SalesOrder.create(TENANT, PARTNER, null, null, null, null, "COP", "idem-key-0000000001",
                List.of(), ACTOR))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void una_linea_con_cantidad_cero_o_descuento_mayor_al_valor_se_rechaza() {
        assertThatThrownBy(() -> crear(List.of(new OrderLineDraft(SKU, 0, new BigDecimal("100"), null, null, null))))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);

        assertThatThrownBy(() -> crear(List.of(
                new OrderLineDraft(SKU, 1, new BigDecimal("100"), new BigDecimal("101"), null, null))))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void una_orden_draft_no_se_confirma_sin_pasar_por_validacion() {
        SalesOrder order = crear();

        assertThatThrownBy(() -> order.confirm(true, false, Map.of(order.getLines().get(0).getId(), UUID.randomUUID()),
                ACTOR, "sin submit"))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.DRAFT);
        assertThat(order.getHistory()).hasSize(1);
    }

    @Test
    void confirmar_sin_credito_es_credit_limit_exceeded_y_no_cambia_el_estado() {
        SalesOrder order = crear();
        order.submit(ACTOR, null);

        assertThatThrownBy(() -> order.confirm(false, true, Map.of(), ACTOR, null))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.CREDIT_LIMIT_EXCEEDED);

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.PENDING_VALIDATION);
        assertThat(order.getCreditStatus()).isEqualTo(CreditStatus.PENDING);
        assertThat(order.getLines().get(0).getStatus()).isEqualTo(LineStatus.OPEN);
    }

    @Test
    void confirmar_sin_reserva_ni_backorder_autorizado_es_insufficient_atp() {
        SalesOrder order = crear();
        order.submit(ACTOR, null);

        assertThatThrownBy(() -> order.confirm(true, false, Map.of(), ACTOR, null))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.INSUFFICIENT_ATP);

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.PENDING_VALIDATION);
        assertThat(order.getLines().get(0).getStatus()).isEqualTo(LineStatus.OPEN);
    }

    @Test
    void confirmar_con_reserva_deja_la_linea_held_y_registra_cada_transicion_con_actor() {
        SalesOrder order = crear();
        order.submit(ACTOR, "Envio a validacion");
        UUID reservationId = UUID.randomUUID();

        order.confirm(true, false, Map.of(order.getLines().get(0).getId(), reservationId), OTHER_ACTOR, "Credito OK");

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);
        assertThat(order.getCreditStatus()).isEqualTo(CreditStatus.APPROVED);
        assertThat(order.getLines().get(0).getStatus()).isEqualTo(LineStatus.HELD);
        assertThat(order.getLines().get(0).getReservationId()).isEqualTo(reservationId);

        List<OrderStatusHistory> history = order.getHistory();
        assertThat(history).extracting(OrderStatusHistory::getToStatus).containsExactly(
                SalesOrderStatus.DRAFT, SalesOrderStatus.PENDING_VALIDATION, SalesOrderStatus.CONFIRMED);
        assertThat(history).extracting(OrderStatusHistory::getFromStatus).containsExactly(
                null, SalesOrderStatus.DRAFT, SalesOrderStatus.PENDING_VALIDATION);
        assertThat(history).extracting(OrderStatusHistory::getActorId).containsExactly(ACTOR, ACTOR, OTHER_ACTOR);
        assertThat(history).extracting(OrderStatusHistory::getReason).containsExactly(
                "Orden creada", "Envio a validacion", "Credito OK");
        assertThat(history).isSortedAccordingTo((left, right) -> left.getOccurredAt().compareTo(right.getOccurredAt()));
    }

    @Test
    void confirmar_con_backorder_autorizado_marca_las_lineas_sin_disponibilidad() {
        SalesOrder order = crear();
        order.submit(ACTOR, null);

        order.confirm(true, true, Map.of(), ACTOR, "Backorder autorizado por el fabricante");

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);
        assertThat(order.getLines().get(0).getStatus()).isEqualTo(LineStatus.BACKORDER);
        assertThat(order.getLines().get(0).getReservationId()).isNull();
    }

    @Test
    void asignar_crea_un_cumplimiento_por_linea_y_solo_desde_confirmada() {
        SalesOrder order = crear();
        assertThatThrownBy(() -> order.allocate(ACTOR, null))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        confirmar(order, UUID.randomUUID());
        order.allocate(ACTOR, "Asignacion a bodega");

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.ALLOCATED);
        assertThat(order.getFulfillments()).hasSize(1);
        assertThat(order.getFulfillments().get(0).getType()).isEqualTo(FulfillmentType.STOCK);
        assertThat(order.getFulfillments().get(0).getStatus()).isEqualTo(FulfillmentStatus.PENDING);
        assertThat(order.getFulfillments().get(0).getOrderLineId()).isEqualTo(order.getLines().get(0).getId());
        assertThat(order.getHistory().get(order.getHistory().size() - 1).getToStatus()).isEqualTo(SalesOrderStatus.ALLOCATED);
    }

    @Test
    void cancelar_confirmada_libera_reservas_y_devuelve_el_cupo() {
        SalesOrder order = crear();
        UUID reservationId = UUID.randomUUID();
        confirmar(order, reservationId);

        List<UUID> released = order.cancel(ACTOR, "El cliente desiste");

        assertThat(released).containsExactly(reservationId);
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.CANCELLED);
        assertThat(order.getCreditStatus()).isEqualTo(CreditStatus.RELEASED);
        assertThat(order.getLines().get(0).getStatus()).isEqualTo(LineStatus.RELEASED);

        assertThatThrownBy(() -> order.cancel(ACTOR, "otra vez"))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void cancelar_un_borrador_no_tiene_reservas_que_liberar() {
        SalesOrder order = crear();

        List<UUID> released = order.cancel(ACTOR, null);

        assertThat(released).isEmpty();
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.CANCELLED);
        assertThat(order.getCreditStatus()).isEqualTo(CreditStatus.PENDING);
    }

    @Test
    void poner_en_espera_y_reanudar_respetan_la_maquina_de_estados() {
        SalesOrder order = crear();
        assertThatThrownBy(() -> order.hold(ACTOR, null))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        order.submit(ACTOR, null);
        order.hold(ACTOR, "Falta confirmar cupo");
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.ON_HOLD);
        assertThatThrownBy(() -> order.confirm(true, true, Map.of(), ACTOR, null))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        order.resume(ACTOR, "Cupo confirmado");
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.PENDING_VALIDATION);
        assertThatThrownBy(() -> order.resume(ACTOR, null))
                .isInstanceOf(DomainException.class)
                .extracting(exception -> ((DomainException) exception).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void dos_transiciones_seguidas_nunca_comparten_instante() {
        SalesOrder order = crear();
        order.submit(ACTOR, null);
        order.confirm(true, false, Map.of(order.getLines().get(0).getId(), UUID.randomUUID()), ACTOR, null);

        List<OrderStatusHistory> history = order.getHistory();
        for (int i = 1; i < history.size(); i++) {
            assertThat(history.get(i).getOccurredAt()).isAfter(history.get(i - 1).getOccurredAt());
        }
    }

    @Test
    void el_historial_es_de_solo_lectura_hacia_fuera() {
        SalesOrder order = crear();

        assertThatThrownBy(() -> order.getHistory().add(null)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> order.getLines().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    private static SalesOrder crear() {
        return crear(lineas());
    }

    private static SalesOrder crear(List<OrderLineDraft> lines) {
        return SalesOrder.create(TENANT, PARTNER, null, null, null, null, "COP", "idem-key-0000000001", lines, ACTOR);
    }

    private static List<OrderLineDraft> lineas() {
        return List.of(new OrderLineDraft(SKU, 2, new BigDecimal("4250000"), new BigDecimal("510000"),
                BigDecimal.ZERO, 12));
    }

    private static void confirmar(SalesOrder order, UUID reservationId) {
        order.submit(ACTOR, null);
        order.confirm(true, false, Map.of(order.getLines().get(0).getId(), reservationId), ACTOR, null);
    }
}

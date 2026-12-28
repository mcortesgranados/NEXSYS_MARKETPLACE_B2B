package com.nexsys.marketplace.logistics.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Pruebas de dominio de logistics (WF-38/WF-39): maquina SM-06 del envio, unicidad del serial en
 * envios activos y ciclo del RMA con reposicion o nota credito.
 */
class LogisticsTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ORDER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID LINE = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID SKU = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID SERIAL_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID NODE = UUID.fromString("66666666-6666-6666-6666-666666666666");
    private static final UUID SHIPMENT_A = UUID.fromString("77777777-7777-7777-7777-777777777777");
    private static final UUID SHIPMENT_B = UUID.fromString("88888888-8888-8888-8888-888888888888");
    private static final UUID NOTE = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");

    @Test
    void el_envio_recorre_sm_06_y_deja_tracking() {
        Shipment shipment = Shipment.created(TENANT, ORDER, "DHL", "GUIA-1", NOW);
        shipment.addLine(LINE, 1, SERIAL_ID);

        shipment.pick(NOW);
        shipment.ship(NOW);
        shipment.markInTransit(NOW, null);
        shipment.deliver("Ana Perez", "https://docs.example/pod.png", NOW, NOW);

        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(shipment.getShippedAt()).isEqualTo(NOW);
        assertThat(shipment.getProofOfDelivery().getReceivedBy()).isEqualTo("Ana Perez");
        assertThat(shipment.getTracking()).extracting(TrackingEvent::getCode)
                .containsExactly("PICKING", "SHIPPED", "IN_TRANSIT", "DELIVERED");
    }

    @Test
    void una_transicion_ilegal_no_cambia_el_estado() {
        Shipment shipment = Shipment.created(TENANT, ORDER, "DHL", null, NOW);
        shipment.addLine(LINE, 1, SERIAL_ID);

        DomainException earlyShip = catchThrowableOfType(() -> shipment.ship(NOW), DomainException.class);
        assertThat(earlyShip.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CREATED);

        DomainException earlyDeliver = catchThrowableOfType(
                () -> shipment.deliver("Ana", null, NOW, NOW), DomainException.class);
        assertThat(earlyDeliver.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CREATED);

        shipment.pick(NOW);
        shipment.ship(NOW);
        shipment.markInTransit(NOW, "En ruta");
        shipment.deliver("Ana", null, NOW, NOW);
        DomainException cancelDelivered = catchThrowableOfType(
                () -> shipment.cancel(NOW, "tarde"), DomainException.class);
        assertThat(cancelDelivered.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
    }

    @Test
    void despachar_sin_serial_es_serial_not_assigned() {
        Shipment shipment = Shipment.created(TENANT, ORDER, "DHL", null, NOW);
        shipment.addLine(LINE, 2, null);
        shipment.pick(NOW);

        DomainException error = catchThrowableOfType(() -> shipment.ship(NOW), DomainException.class);

        assertThat(error.errorCode()).isEqualTo(ErrorCode.SERIAL_NOT_ASSIGNED);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.PICKING);
    }

    @Test
    void el_pod_exige_receptor_y_fecha() {
        Shipment shipment = Shipment.created(TENANT, ORDER, "DHL", null, NOW);
        shipment.addLine(LINE, 1, SERIAL_ID);
        shipment.pick(NOW);
        shipment.ship(NOW);
        shipment.markInTransit(NOW, null);

        DomainException noReceiver = catchThrowableOfType(
                () -> shipment.deliver("  ", null, NOW, NOW), DomainException.class);
        assertThat(noReceiver.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);

        DomainException noDate = catchThrowableOfType(
                () -> shipment.deliver("Ana", null, null, NOW), DomainException.class);
        assertThat(noDate.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
        assertThat(shipment.getProofOfDelivery()).isNull();
    }

    @Test
    void un_envio_creado_o_en_picking_se_cancela_y_no_despues() {
        Shipment shipment = Shipment.created(TENANT, ORDER, "DHL", null, NOW);
        shipment.addLine(LINE, 1, SERIAL_ID);
        shipment.pick(NOW);
        shipment.cancel(NOW, "Sin stock");

        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CANCELLED);
        DomainException again = catchThrowableOfType(() -> shipment.retry(NOW), DomainException.class);
        assertThat(again.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void el_serial_no_viaja_en_dos_envios_activos_y_se_libera_al_entregar() {
        Serial serial = Serial.inStock(TENANT, SKU, "SN-001", NODE, NOW);
        assertThat(serial.getStatus()).isEqualTo(SerialStatus.IN_STOCK);

        serial.assignTo(SHIPMENT_A, NOW);
        DomainException clash = catchThrowableOfType(
                () -> serial.assignTo(SHIPMENT_B, NOW), DomainException.class);
        assertThat(clash.errorCode()).isEqualTo(ErrorCode.CONFLICT);
        assertThat(serial.getActiveShipmentId()).isEqualTo(SHIPMENT_A);

        serial.markInTransit(NOW);
        DomainException twice = catchThrowableOfType(() -> serial.markInTransit(NOW), DomainException.class);
        assertThat(twice.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        serial.markDelivered(NOW);
        assertThat(serial.getStatus()).isEqualTo(SerialStatus.DELIVERED);
        assertThat(serial.getActiveShipmentId()).isNull();
    }

    @Test
    void el_serial_de_un_envio_cancelado_vuelve_a_estar_disponible() {
        Serial serial = Serial.inStock(TENANT, SKU, "SN-002", NODE, NOW);
        serial.assignTo(SHIPMENT_A, NOW);
        serial.releaseFromShipment(NOW);

        assertThat(serial.getActiveShipmentId()).isNull();
        assertThat(serial.getStatus()).isEqualTo(SerialStatus.IN_STOCK);
        serial.assignTo(SHIPMENT_B, NOW);
        assertThat(serial.getActiveShipmentId()).isEqualTo(SHIPMENT_B);
    }

    @Test
    void el_rma_sin_reposicion_acredita_solo_si_el_importe_cuadra() {
        Rma rma = Rma.requested(TENANT, ORDER, LINE, SKU, SERIAL_ID, 1, "Equipo danado", NODE,
                new BigDecimal("1000"), NOW);
        assertThat(rma.getStatus()).isEqualTo(RmaStatus.REQUESTED);

        DomainException early = catchThrowableOfType(() -> rma.receive(RmaResolution.SCRAP, NOW), DomainException.class);
        assertThat(early.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        rma.approve(NOW);
        rma.receive(RmaResolution.SCRAP, NOW);
        assertThat(rma.getStatus()).isEqualTo(RmaStatus.RECEIVED);
        assertThat(rma.getResolution()).isEqualTo(RmaResolution.SCRAP);

        DomainException mismatch = catchThrowableOfType(
                () -> rma.credit(NOTE, new BigDecimal("999"), NOW), DomainException.class);
        assertThat(mismatch.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(rma.getStatus()).isEqualTo(RmaStatus.RECEIVED);

        rma.credit(NOTE, new BigDecimal("1000"), NOW);
        assertThat(rma.getStatus()).isEqualTo(RmaStatus.CREDITED);
        assertThat(rma.getCreditNoteId()).isEqualTo(NOTE);
    }

    @Test
    void el_rma_con_reposicion_cierra_al_recibir_y_no_se_acredita() {
        Rma rma = Rma.requested(TENANT, ORDER, LINE, SKU, null, 2, "Sobra mercancia", NODE,
                new BigDecimal("500"), NOW);
        rma.approve(NOW);
        rma.receive(RmaResolution.RESTOCK, NOW);

        assertThat(rma.getStatus()).isEqualTo(RmaStatus.CLOSED);
        assertThat(rma.getResolution()).isEqualTo(RmaResolution.RESTOCK);

        DomainException credit = catchThrowableOfType(() -> rma.credit(NOTE, new BigDecimal("500"), NOW),
                DomainException.class);
        assertThat(credit.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        DomainException again = catchThrowableOfType(() -> rma.receive(RmaResolution.RESTOCK, NOW),
                DomainException.class);
        assertThat(again.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void el_rma_rechazado_no_avanza_ni_admite_cantidad_cero() {
        assertThatThrownBy(() -> Rma.requested(TENANT, ORDER, LINE, SKU, null, 0, "x", NODE, null, NOW))
                .isInstanceOf(DomainException.class).hasMessageContaining("positiva");
        assertThatThrownBy(() -> Rma.requested(TENANT, ORDER, LINE, SKU, null, 1, " ", NODE, null, NOW))
                .isInstanceOf(DomainException.class).hasMessageContaining("motivo");

        Rma rma = Rma.requested(TENANT, ORDER, LINE, SKU, null, 1, "No procede", NODE, null, NOW);
        rma.reject(NOW);
        assertThat(rma.getStatus()).isEqualTo(RmaStatus.REJECTED);
        DomainException approveRejected = catchThrowableOfType(() -> rma.approve(NOW), DomainException.class);
        assertThat(approveRejected.errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }
}

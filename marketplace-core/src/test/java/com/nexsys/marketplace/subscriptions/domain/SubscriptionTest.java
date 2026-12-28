package com.nexsys.marketplace.subscriptions.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Maquina de estados y reglas de E10 con JUnit puro: suscripcion (WF-34/WF-35/WF-37), prorrateo
 * ACT/365, entitlement y renovacion (WF-36).
 */
class SubscriptionTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();
    private static final UUID SKU = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final LocalDate START = LocalDate.of(2026, 1, 1);

    private static Subscription nueva(int quantity) {
        return Subscription.create(TENANT, PARTNER, null, SKU, quantity, 12, START, true, "COP",
                new BigDecimal("365.00"), null, NOW);
    }

    private static Subscription activa(int quantity) {
        Subscription subscription = nueva(quantity);
        subscription.startProvisioning(NOW);
        subscription.assignManufacturerSubscription("MFG-SUB-1", NOW);
        subscription.activate(NOW);
        return subscription;
    }

    private static void assertDomain(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run).isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(expected));
    }

    @Test
    void crear_deja_draft_con_fin_sugerido_e_importe_del_termino() {
        Subscription subscription = nueva(100);

        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.DRAFT);
        assertThat(subscription.getEndDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(subscription.termAmount()).isEqualByComparingTo("438000.0000");

        subscription.startProvisioning(NOW);
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.PROVISIONING);
    }

    @Test
    void no_se_crea_sin_asientos_plazo_o_precio_valido() {
        assertDomain(() -> Subscription.create(TENANT, PARTNER, null, SKU, 0, 12, START, true, "COP",
                BigDecimal.TEN, null, NOW), ErrorCode.VALIDATION_FAILED);
        assertDomain(() -> Subscription.create(TENANT, PARTNER, null, SKU, 1, 0, START, true, "COP",
                BigDecimal.TEN, null, NOW), ErrorCode.VALIDATION_FAILED);
        assertDomain(() -> Subscription.create(TENANT, PARTNER, null, SKU, 1, 12, START, true, "COP",
                new BigDecimal("-1"), null, NOW), ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void cinco_fallos_con_backoff_1_5_30_120_dejan_provisioning_failed() {
        Subscription subscription = nueva(10);
        subscription.startProvisioning(NOW);

        Instant at = NOW;
        int[] expectedSeconds = {1, 5, 30, 120};
        for (int attempt = 1; attempt <= 4; attempt++) {
            boolean failed = subscription.registerProvisioningFailure("timeout " + attempt, at);
            assertThat(failed).isFalse();
            assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.PROVISIONING);
            assertThat(subscription.getProvisioningAttempts()).isEqualTo(attempt);
            assertThat(subscription.getNextProvisioningAttemptAt()).isEqualTo(at.plusSeconds(expectedSeconds[attempt - 1]));
        }
        boolean failed = subscription.registerProvisioningFailure("timeout 5", at);

        assertThat(failed).isTrue();
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.PROVISIONING_FAILED);
        assertThat(subscription.getProvisioningAttempts()).isEqualTo(5);
        assertThat(subscription.getLastProvisioningError()).isEqualTo("timeout 5");
        assertThat(subscription.getNextProvisioningAttemptAt()).isNull();
    }

    @Test
    void el_reintento_manual_reinicia_los_intentos() {
        Subscription subscription = nueva(10);
        subscription.startProvisioning(NOW);
        for (int attempt = 0; attempt < 5; attempt++) {
            subscription.registerProvisioningFailure("timeout", NOW);
        }
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.PROVISIONING_FAILED);

        subscription.startProvisioning(NOW.plusSeconds(60));

        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.PROVISIONING);
        assertThat(subscription.getProvisioningAttempts()).isZero();
        assertThat(subscription.getLastProvisioningError()).isNull();
    }

    @Test
    void activar_exige_id_del_fabricante_y_solo_desde_provisioning() {
        Subscription subscription = nueva(10);
        assertDomain(() -> subscription.activate(NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
        subscription.startProvisioning(NOW);
        assertDomain(() -> subscription.activate(NOW), ErrorCode.VALIDATION_FAILED);

        subscription.assignManufacturerSubscription("MFG-SUB-9", NOW);
        subscription.activate(NOW);

        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(subscription.getManufacturerSubscriptionId()).isEqualTo("MFG-SUB-9");
        assertDomain(() -> subscription.activate(NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void revocar_el_entitlement_suspende_con_motivo() {
        Subscription subscription = activa(10);

        subscription.suspend("ENTITLEMENT_REVOKED", NOW);

        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.SUSPENDED);
        assertThat(subscription.getStatusReason()).isEqualTo("ENTITLEMENT_REVOKED");
        assertDomain(() -> nueva(10).suspend("X", NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void cambiar_asientos_en_suspended_es_409_y_la_cantidad_no_cambia() {
        Subscription subscription = activa(10);
        subscription.suspend("ENTITLEMENT_REVOKED", NOW);

        assertDomain(() -> subscription.applySeatChange(5, START.plusDays(30), NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThat(subscription.getQuantity()).isEqualTo(10);
    }

    @Test
    void asiento_que_deja_cantidad_negativa_es_422_y_no_cambia_la_cantidad() {
        Subscription subscription = activa(10);

        assertDomain(() -> subscription.applySeatChange(-11, START.plusDays(30), NOW), ErrorCode.SEAT_QUANTITY_NEGATIVE);
        assertThat(subscription.getQuantity()).isEqualTo(10);

        subscription.applySeatChange(-10, START.plusDays(30), NOW);
        assertThat(subscription.getQuantity()).isZero();
    }

    @Test
    void prorrateo_act_365_exacto_y_dias_fuera_de_vigencia() {
        // 12 dias sobre 365 con precio anual de 4.380,00 por asiento = 144,00 exactos.
        assertThat(SeatProration.prorate(1, new BigDecimal("365.00"), START, START.plusDays(12)))
                .isEqualByComparingTo("144.0000");
        // Un cambio por todos los asientos a inicio del periodo prorratea el importe del periodo.
        assertThat(SeatProration.prorate(100, new BigDecimal("365.00"), START, START.plusMonths(12)))
                .isEqualByComparingTo("438000.0000");
        assertThat(SeatProration.prorate(5, new BigDecimal("365.00"), START.plusMonths(12), START.plusMonths(12)))
                .isEqualByComparingTo("0");
        assertThat(SeatProration.prorate(-10, new BigDecimal("365.00"), START, START.plusMonths(12)))
                .isEqualByComparingTo("-43800.0000");
    }

    @Test
    void alta_y_baja_el_mismo_dia_dejan_delta_neto_cero() {
        Subscription subscription = activa(100);
        LocalDate effective = START.plusDays(180);

        BigDecimal alta = SeatProration.prorate(10, subscription.getUnitPrice(), effective, subscription.getEndDate());
        subscription.applySeatChange(10, effective, NOW);
        BigDecimal baja = SeatProration.prorate(-10, subscription.getUnitPrice(), effective, subscription.getEndDate());
        subscription.applySeatChange(-10, effective, NOW);

        assertThat(alta.add(baja)).isEqualByComparingTo("0");
        assertThat(subscription.getQuantity()).isEqualTo(100);
    }

    @Test
    void cancelar_fuera_de_ventana_es_cancellation_window_closed() {
        Subscription subscription = activa(10);

        assertDomain(() -> subscription.cancel(LocalDate.of(2026, 12, 20), "tarde", NOW),
                ErrorCode.CANCELLATION_WINDOW_CLOSED);
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);

        subscription.cancel(LocalDate.of(2026, 11, 15), "ya no se usa", NOW);
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
        assertThat(subscription.getCancellationReason()).isEqualTo("ya no se usa");
        assertDomain(() -> subscription.cancel(LocalDate.of(2026, 2, 1), "otra vez", NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void cancelar_el_aprovisionamiento_no_exige_ventana() {
        Subscription subscription = nueva(10);
        subscription.startProvisioning(NOW);

        subscription.cancel(LocalDate.of(2026, 12, 20), "sin cupo", NOW);

        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
    }

    @Test
    void la_renovacion_extiende_la_vigencia_y_recalcula_el_importe_no_consumido() {
        Subscription subscription = activa(10);
        // 183 dias de 365 sobre 43.800,00 anuales de 10 asientos = 21.960,00 exactos.
        assertThat(subscription.unusedAmount(LocalDate.of(2026, 7, 2))).isEqualByComparingTo("21960.0000");

        subscription.extendForRenewal(NOW);

        assertThat(subscription.getStartDate()).isEqualTo(START);
        assertThat(subscription.getEndDate()).isEqualTo(LocalDate.of(2028, 1, 1));
    }

    @Test
    void entitlement_recibido_se_activa_una_sola_vez_y_compara_asientos() {
        Entitlement entitlement = Entitlement.received(TENANT, UUID.randomUUID(), "MFG-ENT-1", 100, NOW.plusSeconds(3600), NOW);
        assertThat(entitlement.getStatus()).isEqualTo(EntitlementStatus.RECEIVED);
        assertThat(entitlement.matches(100)).isTrue();
        assertThat(entitlement.matches(99)).isFalse();

        entitlement.activate(NOW);
        assertThat(entitlement.getStatus()).isEqualTo(EntitlementStatus.ACTIVE);
        assertDomain(() -> entitlement.activate(NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
        entitlement.revoke(NOW);
        assertThat(entitlement.getStatus()).isEqualTo(EntitlementStatus.REVOKED);
    }

    @Test
    void renovacion_scheduled_quoted_pending_payment_renewed_y_alternos() {
        Renewal renewal = Renewal.scheduled(TENANT, UUID.randomUUID(), START.plusMonths(12), "COP", NOW);
        assertThat(renewal.getStatus()).isEqualTo(RenewalStatus.SCHEDULED);
        assertDomain(() -> renewal.complete(NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);

        renewal.quote(UUID.randomUUID(), new BigDecimal("438000"), NOW);
        assertThat(renewal.getStatus()).isEqualTo(RenewalStatus.QUOTED);
        assertDomain(() -> renewal.quote(UUID.randomUUID(), new BigDecimal("1"), NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);

        renewal.markPendingPayment(NOW);
        renewal.complete(NOW);
        assertThat(renewal.getStatus()).isEqualTo(RenewalStatus.RENEWED);
        assertThat(renewal.getCompletedAt()).isEqualTo(NOW);

        Renewal rechazada = Renewal.scheduled(TENANT, UUID.randomUUID(), START.plusMonths(12), "COP", NOW);
        rechazada.quote(UUID.randomUUID(), new BigDecimal("438000"), NOW);
        rechazada.fail(NOW);
        rechazada.lapse(NOW);
        assertThat(rechazada.getStatus()).isEqualTo(RenewalStatus.LAPSED);
        assertDomain(() -> rechazada.lapse(NOW), ErrorCode.ILLEGAL_STATE_TRANSITION);
    }
}

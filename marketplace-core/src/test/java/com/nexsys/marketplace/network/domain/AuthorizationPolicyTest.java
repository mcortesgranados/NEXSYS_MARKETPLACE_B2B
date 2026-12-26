package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-05: AuthorizationPolicy con reloj fijo. Autorizacion vigente permite; fuera de vigencia o con otro
 * territorio deniega con 403 NOT_AUTHORIZED; la revocacion surte efecto en la evaluacion siguiente; una
 * certificacion vencida no habilita la venta que la exige.
 */
class AuthorizationPolicyTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PARTNER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID MANUFACTURER = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID ACTOR = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final LocalDate TODAY = LocalDate.parse("2026-06-15");
    private static final Clock JUNE_2026 = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC);
    private static final Clock JANUARY_2027 = Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC);

    private final InMemoryAuthorizations authorizations = new InMemoryAuthorizations();
    private final InMemoryCertifications certifications = new InMemoryCertifications();

    private ManufacturerAuthorization grant(String territory, String segment, LocalDate from, LocalDate to) {
        return authorizations.save(ManufacturerAuthorization.grant(UUID.randomUUID(), TENANT, MANUFACTURER, PARTNER,
                AuthorizationType.RESELLER, territory, segment, from, to, ACTOR));
    }

    @Test
    void la_fecha_de_evaluacion_sale_del_reloj_inyectado() {
        AuthorizationPolicy policy = new AuthorizationPolicy(authorizations, certifications, JUNE_2026);
        assertThat(policy.today()).isEqualTo(TODAY);
    }

    @Test
    void autorizacion_vigente_permite_y_otro_territorio_deniega_con_403_not_authorized() {
        grant("CO", "ENTERPRISE", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"));
        AuthorizationPolicy policy = new AuthorizationPolicy(authorizations, certifications, JUNE_2026);

        assertThat(policy.isAuthorized(PARTNER, MANUFACTURER, "co", "enterprise")).isTrue();
        assertThat(policy.isAuthorized(PARTNER, MANUFACTURER, "PE", "ENTERPRISE")).isFalse();
        assertThat(policy.isAuthorized(PARTNER, MANUFACTURER, "CO", "SMB")).isFalse();
        policy.requireAuthorized(PARTNER, MANUFACTURER, "CO", "ENTERPRISE");

        assertThatThrownBy(() -> policy.requireAuthorized(PARTNER, MANUFACTURER, "PE", "ENTERPRISE"))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("autorizacion vigente")
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.NOT_AUTHORIZED);
    }

    @Test
    void una_autorizacion_con_valid_to_anterior_a_la_fecha_ya_no_autoriza() {
        grant("CO", "ENTERPRISE", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"));
        AuthorizationPolicy enEnero2027 = new AuthorizationPolicy(authorizations, certifications, JANUARY_2027);

        assertThat(enEnero2027.isAuthorized(PARTNER, MANUFACTURER, "CO", "ENTERPRISE")).isFalse();
        assertThatThrownBy(() -> enEnero2027.requireAuthorized(PARTNER, MANUFACTURER, "CO", "ENTERPRISE"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.NOT_AUTHORIZED);
    }

    @Test
    void una_autorizacion_revocada_deja_de_autorizar_en_la_siguiente_evaluacion() {
        ManufacturerAuthorization authorization = grant("CO", "ENTERPRISE",
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"));
        AuthorizationPolicy policy = new AuthorizationPolicy(authorizations, certifications, JUNE_2026);
        assertThat(policy.isAuthorized(PARTNER, MANUFACTURER, "CO", "ENTERPRISE")).isTrue();

        authorization.revoke(ACTOR, "incumplimiento contractual", Instant.parse("2026-06-15T11:00:00Z"));

        assertThat(policy.isAuthorized(PARTNER, MANUFACTURER, "CO", "ENTERPRISE")).isFalse();
        assertThat(authorization.getStatus()).isEqualTo(AuthorizationStatus.REVOKED);
        assertThat(authorization.getRevokedBy()).isEqualTo(ACTOR);
        assertThat(authorization.getRevokeReason()).isEqualTo("incumplimiento contractual");
        assertThatThrownBy(() -> authorization.revoke(ACTOR, "otra vez", Instant.now()))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void el_comodin_cubre_cualquier_territorio_y_segmento() {
        grant("*", "*", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"));
        AuthorizationPolicy policy = new AuthorizationPolicy(authorizations, certifications, JUNE_2026);

        assertThat(policy.isAuthorized(PARTNER, MANUFACTURER, "PE", "PYME")).isTrue();
        assertThat(policy.isAuthorized(PARTNER, MANUFACTURER, "CO", "ENTERPRISE")).isTrue();
    }

    @Test
    void una_certificacion_vencida_no_habilita_la_venta_que_la_exige() {
        certifications.save(Certification.register(UUID.randomUUID(), TENANT, MANUFACTURER, PARTNER, "sol-2025",
                LocalDate.parse("2025-01-01"), LocalDate.parse("2025-12-31"), ACTOR));
        AuthorizationPolicy policy = new AuthorizationPolicy(authorizations, certifications, JUNE_2026);

        assertThat(policy.isCertified(PARTNER, MANUFACTURER, "SOL-2025")).isFalse();
        assertThatThrownBy(() -> policy.requireCertified(PARTNER, MANUFACTURER, "SOL-2025"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.NOT_AUTHORIZED);

        certifications.save(Certification.register(UUID.randomUUID(), TENANT, MANUFACTURER, PARTNER, "SOL-2026",
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"), ACTOR));
        assertThat(policy.isCertified(PARTNER, MANUFACTURER, "sol-2026")).isTrue();
        policy.requireCertified(PARTNER, MANUFACTURER, "SOL-2026");
        assertThat(policy.isCertified(PARTNER, MANUFACTURER, "SOL-OTRA")).isFalse();
    }

    private static final class InMemoryAuthorizations implements ManufacturerAuthorizationRepository {

        private final List<ManufacturerAuthorization> items = new ArrayList<>();

        @Override
        public ManufacturerAuthorization save(ManufacturerAuthorization authorization) {
            items.removeIf(existing -> existing.getId().equals(authorization.getId()));
            items.add(authorization);
            return authorization;
        }

        @Override
        public Optional<ManufacturerAuthorization> findById(UUID tenantId, UUID id) {
            return items.stream().filter(item -> item.getId().equals(id) && item.getTenantId().equals(tenantId)).findFirst();
        }

        @Override
        public List<ManufacturerAuthorization> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId) {
            return items.stream()
                    .filter(item -> item.getPartnerId().equals(partnerId) && item.getManufacturerId().equals(manufacturerId))
                    .toList();
        }

        @Override
        public List<ManufacturerAuthorization> findByManufacturer(UUID manufacturerId, UUID partnerId) {
            return items.stream()
                    .filter(item -> item.getManufacturerId().equals(manufacturerId))
                    .filter(item -> partnerId == null || item.getPartnerId().equals(partnerId))
                    .toList();
        }

        @Override
        public boolean existsActiveDuplicate(UUID tenantId, UUID manufacturerId, UUID partnerId, AuthorizationType type,
                                             String territory, String segment) {
            return items.stream().anyMatch(item -> item.getStatus() == AuthorizationStatus.ACTIVE
                    && item.getManufacturerId().equals(manufacturerId) && item.getPartnerId().equals(partnerId)
                    && item.getAuthorizationType() == type && item.getTerritory().equals(territory)
                    && item.getSegment().equals(segment));
        }
    }

    private static final class InMemoryCertifications implements CertificationRepository {

        private final List<Certification> items = new ArrayList<>();

        @Override
        public Certification save(Certification certification) {
            items.add(certification);
            return certification;
        }

        @Override
        public List<Certification> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId) {
            return items.stream()
                    .filter(item -> item.getPartnerId().equals(partnerId) && item.getManufacturerId().equals(manufacturerId))
                    .toList();
        }

        @Override
        public boolean existsByCode(UUID tenantId, UUID partnerId, UUID manufacturerId, String code) {
            return items.stream().anyMatch(item -> item.getPartnerId().equals(partnerId)
                    && item.getManufacturerId().equals(manufacturerId) && item.getCode().equalsIgnoreCase(code));
        }
    }
}

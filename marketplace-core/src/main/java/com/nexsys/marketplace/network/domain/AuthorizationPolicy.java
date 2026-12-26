package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Regla de autorizacion de la red comercial (WF-05, 02 §4.2 invariantes):
 *
 * <ul>
 *   <li>Un partner no puede comprar de un fabricante sin autorizacion {@code ACTIVE} vigente para su
 *       territorio y segmento ({@link ManufacturerAuthorization#isEffectiveFor}).</li>
 *   <li>Una certificacion vencida o revocada no habilita la venta que la exige ({@link #isCertified}).</li>
 * </ul>
 *
 * <p>El reloj es inyectable ({@link Clock}): {@link #today()} es la fecha de evaluacion, de modo que las
 * pruebas fijan el dia con {@code Clock.fixed(...)}. Una revocacion escrita en la misma transaccion se
 * ve en la siguiente evaluacion porque la consulta lee el estado actual de las filas.</p>
 */
public class AuthorizationPolicy {

    private final ManufacturerAuthorizationRepository authorizations;
    private final CertificationRepository certifications;
    private final Clock clock;

    public AuthorizationPolicy(ManufacturerAuthorizationRepository authorizations,
                               CertificationRepository certifications, Clock clock) {
        this.authorizations = authorizations;
        this.certifications = certifications;
        this.clock = clock;
    }

    /** Fecha de evaluacion segun el reloj del sistema (inyectable en pruebas). */
    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Autorizacion vigente hoy para el territorio y el segmento pedidos. */
    public boolean isAuthorized(UUID partnerId, UUID manufacturerId, String territory, String segment) {
        return isAuthorized(partnerId, manufacturerId, territory, segment, today());
    }

    public boolean isAuthorized(UUID partnerId, UUID manufacturerId, String territory, String segment,
                                LocalDate onDate) {
        return authorizations.findByPartnerAndManufacturer(partnerId, manufacturerId).stream()
                .anyMatch(authorization -> authorization.isEffectiveFor(onDate, territory, segment));
    }

    /** Como {@link #isAuthorized} pero responde {@code 403 NOT_AUTHORIZED} si no hay autorizacion. */
    public void requireAuthorized(UUID partnerId, UUID manufacturerId, String territory, String segment) {
        LocalDate onDate = today();
        if (!isAuthorized(partnerId, manufacturerId, territory, segment, onDate)) {
            throw new DomainException(ErrorCode.NOT_AUTHORIZED,
                    "El partner no tiene autorizacion vigente del fabricante para " + territory + "/" + segment
                            + " el " + onDate);
        }
    }

    /** Certificacion vigente hoy con el codigo pedido (una vencida o revocada no cuenta). */
    public boolean isCertified(UUID partnerId, UUID manufacturerId, String code) {
        return isCertified(partnerId, manufacturerId, code, today());
    }

    public boolean isCertified(UUID partnerId, UUID manufacturerId, String code, LocalDate onDate) {
        if (code == null || code.isBlank()) {
            return false;
        }
        return certifications.findByPartnerAndManufacturer(partnerId, manufacturerId).stream()
                .anyMatch(certification -> certification.getCode().equalsIgnoreCase(code.trim())
                        && certification.isValidAt(onDate));
    }

    /** Como {@link #isCertified} pero responde {@code 403 NOT_AUTHORIZED} si no hay certificacion vigente. */
    public void requireCertified(UUID partnerId, UUID manufacturerId, String code) {
        if (!isCertified(partnerId, manufacturerId, code)) {
            throw new DomainException(ErrorCode.NOT_AUTHORIZED,
                    "El partner no tiene la certificacion " + code + " vigente del fabricante");
        }
    }
}

package com.nexsys.marketplace.catalog.domain;

import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Especificacion de elegibilidad de un partner sobre el catalogo (WF-11, 02 §4.2 y §4.4). Un SKU es
 * visible para el partner solo si su fabricante cumple <b>las dos</b> condiciones en la fecha de
 * evaluacion ({@code onDate}, reloj inyectado):
 *
 * <ul>
 *   <li><b>Autorizacion vigente</b> ({@link #isAuthorized}): la misma regla de
 *       {@code AuthorizationPolicy.isAuthorized} de WF-05 — autorizacion {@code ACTIVE}, fecha dentro de
 *       {@code [validFrom, validTo]} y territorio/segmento del partner cubiertos por los concedidos
 *       ({@code *} es comodin). Un partner sin territorio o sin segmento no queda cubierto por nada.</li>
 *   <li><b>Contrato activo vigente</b> ({@link #hasActiveContract}): la misma regla de
 *       {@code Contract.isEffectiveAt} de WF-08 — contrato {@code ACTIVE} con {@code onDate} dentro de
 *       {@code [validFrom, validTo]}.</li>
 * </ul>
 *
 * <p>Un partner que no esta {@code ACTIVE} (BLOQUEADO o INACTIVO) no tiene fabricantes elegibles. Si no
 * hay autorizacion o no hay contrato, el fabricante queda fuera: la busqueda devuelve un conjunto vacio,
 * no un {@code 403}.</p>
 */
public final class PartnerEligibilitySpec {

    public static final String ANY = "*";

    private final UUID partnerId;
    private final String territory;
    private final String segment;
    private final LocalDate onDate;

    public PartnerEligibilitySpec(UUID partnerId, String territory, String segment, LocalDate onDate) {
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.territory = territory;
        this.segment = segment;
        this.onDate = Objects.requireNonNull(onDate, "onDate");
    }

    public static PartnerEligibilitySpec of(PartnerSnapshot partner, LocalDate onDate) {
        Objects.requireNonNull(partner, "partner");
        return new PartnerEligibilitySpec(partner.partnerId(), partner.territory(), partner.segment(), onDate);
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public LocalDate getOnDate() {
        return onDate;
    }

    /** {@code true} si la autorizacion esta ACTIVE, vigente en {@code onDate} y cubre territorio y segmento. */
    public boolean isAuthorized(PartnerAuthorizationSnapshot authorization) {
        if (authorization == null || !"ACTIVE".equalsIgnoreCase(authorization.status())) {
            return false;
        }
        if (authorization.validFrom() == null || authorization.validTo() == null) {
            return false;
        }
        if (onDate.isBefore(authorization.validFrom()) || onDate.isAfter(authorization.validTo())) {
            return false;
        }
        return covers(authorization.territory(), territory) && covers(authorization.segment(), segment);
    }

    /** {@code true} si el contrato esta ACTIVE y {@code onDate} cae dentro de su vigencia (extremos inclusivos). */
    public boolean hasActiveContract(PartnerContractSnapshot contract) {
        if (contract == null || !"ACTIVE".equalsIgnoreCase(contract.status())) {
            return false;
        }
        if (contract.validFrom() == null || contract.validTo() == null) {
            return false;
        }
        return !onDate.isBefore(contract.validFrom()) && !onDate.isAfter(contract.validTo());
    }

    /**
     * Fabricantes elegibles: los que tienen al menos una autorizacion vigente <b>y</b> al menos un contrato
     * activo vigente. Si el partner no esta {@code ACTIVE} el conjunto es vacio.
     */
    public static Set<UUID> eligibleManufacturers(PartnerSnapshot partner,
                                                  Collection<PartnerAuthorizationSnapshot> authorizations,
                                                  Collection<PartnerContractSnapshot> contracts,
                                                  LocalDate onDate) {
        Objects.requireNonNull(partner, "partner");
        if (!partner.isActive()) {
            return Set.of();
        }
        PartnerEligibilitySpec spec = of(partner, onDate);
        Set<UUID> authorized = new LinkedHashSet<>();
        if (authorizations != null) {
            for (PartnerAuthorizationSnapshot authorization : authorizations) {
                if (spec.isAuthorized(authorization)) {
                    authorized.add(authorization.manufacturerId());
                }
            }
        }
        Set<UUID> eligible = new LinkedHashSet<>();
        if (contracts != null) {
            for (PartnerContractSnapshot contract : contracts) {
                if (spec.hasActiveContract(contract) && authorized.contains(contract.manufacturerId())) {
                    eligible.add(contract.manufacturerId());
                }
            }
        }
        return Set.copyOf(eligible);
    }

    static boolean covers(String granted, String requested) {
        if (granted == null || requested == null || requested.isBlank()) {
            return false;
        }
        return ANY.equals(granted.trim()) || granted.trim().equalsIgnoreCase(requested.trim());
    }
}

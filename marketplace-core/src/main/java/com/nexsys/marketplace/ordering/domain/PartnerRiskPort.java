package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de riesgo del partner (WF-27). Lo implementa {@code ordering.api} sobre la fachada publica del
 * contexto de red; el dominio/aplicacion de ordering no conoce {@code network.api}.
 */
public interface PartnerRiskPort {

    /**
     * Estado de riesgo del partner en el tenant del contexto: {@code NORMAL}, {@code WATCH} o
     * {@code BLOCKED}; vacio si el partner no existe en el tenant.
     */
    Optional<String> riskStatus(UUID partnerId);
}

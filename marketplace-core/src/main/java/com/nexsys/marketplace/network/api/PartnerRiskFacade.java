package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.domain.PartnerRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Fachada del contexto de red para Ordering (PKG-02): expone el estado de riesgo del partner sin que
 * ordering consulte tablas de network. La usa {@code ordering.app.CreditService} para decidir si el
 * partner puede confirmar (WF-27: BLOCKED y WATCH no confirman).
 */
@Component
public class PartnerRiskFacade {

    private final PartnerRepository partners;

    public PartnerRiskFacade(PartnerRepository partners) {
        this.partners = partners;
    }

    /**
     * Estado de riesgo del partner en el tenant del contexto: {@code NORMAL}, {@code WATCH} o
     * {@code BLOCKED}; vacio si el partner no existe en el tenant.
     */
    public Optional<String> riskStatus(UUID partnerId) {
        return partners.findById(partnerId).map(partner -> partner.getRiskStatus().name());
    }
}

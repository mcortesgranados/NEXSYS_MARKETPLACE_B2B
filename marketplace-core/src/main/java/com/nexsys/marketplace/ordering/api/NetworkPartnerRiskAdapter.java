package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.network.api.PartnerRiskFacade;
import com.nexsys.marketplace.ordering.domain.PartnerRiskPort;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador de {@link PartnerRiskPort} (WF-27): delega en la fachada publica de {@code network.api}.
 * Mantiene a {@code ordering.app} sin dependencias de {@code network.api}.
 */
@Component
public class NetworkPartnerRiskAdapter implements PartnerRiskPort {

    private final PartnerRiskFacade partners;

    public NetworkPartnerRiskAdapter(PartnerRiskFacade partners) {
        this.partners = partners;
    }

    @Override
    public Optional<String> riskStatus(UUID partnerId) {
        return partners.riskStatus(partnerId);
    }
}

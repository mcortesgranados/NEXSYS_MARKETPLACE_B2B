package com.nexsys.marketplace.subscriptions.infra;

import com.nexsys.marketplace.subscriptions.domain.ManufacturerProvisioningPort;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * STUB TEMPORAL del fabricante para aprovisionamiento (WF-37). WF-43 ({@code ManufacturerAdapter} por
 * fabricante: catalog, prices, stock, provision, entitlement) reemplaza este adaptador. Hasta entonces
 * responde exito con un id de suscripcion y un entitlement de los mismos asientos pedidos; {@link #observe}
 * no tiene observacion (vacio), de modo que la reconciliacion no inventa discrepancias.
 */
@Component
public class StubManufacturerProvisioningAdapter implements ManufacturerProvisioningPort {

    @Override
    public ProvisioningResult requestProvisioning(ProvisioningRequest request) {
        String suffix = request.subscriptionId().toString().substring(0, 8);
        return new ProvisioningResult(
                "MFG-SUB-" + suffix,
                "MFG-ENT-" + suffix,
                request.quantity(),
                Instant.now().plusSeconds(365L * 24 * 3600));
    }
}

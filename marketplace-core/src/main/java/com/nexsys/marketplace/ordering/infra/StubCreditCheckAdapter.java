package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.CreditCheckPort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * STUB TEMPORAL del cupo de credito. WF-27 ({@code credit_account} + vista {@code credit_exposure})
 * reemplaza este adaptador por la consulta real; hasta entonces toda orden dentro del limite de la
 * prueba se considera con cupo. No forma parte del Corte A como funcionalidad de credito: es el punto
 * de extension que permite que {@code SalesOrder.confirm} exija la verificacion sin inventar datos.
 */
@Component
public class StubCreditCheckAdapter implements CreditCheckPort {

    @Override
    public boolean hasAvailableCredit(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        return true;
    }
}

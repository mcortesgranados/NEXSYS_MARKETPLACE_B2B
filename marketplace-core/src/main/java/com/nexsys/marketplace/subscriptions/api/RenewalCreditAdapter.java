package com.nexsys.marketplace.subscriptions.api;

import com.nexsys.marketplace.ordering.api.CreditFacade;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.subscriptions.domain.RenewalCreditPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Adaptador del cupo para renovaciones (WF-36): usa la fachada publica de Ordering. La reserva corre
 * en una transaccion propia ({@code REQUIRES_NEW}) para que un rechazo por cupo no deje la transaccion
 * de la renovacion marcada como rollback-only.
 */
@Component
public class RenewalCreditAdapter implements RenewalCreditPort {

    private final CreditFacade creditFacade;
    private final TransactionTemplate requiresNew;

    public RenewalCreditAdapter(CreditFacade creditFacade, PlatformTransactionManager transactionManager) {
        this.creditFacade = creditFacade;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean reserve(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        if (amount == null || amount.signum() == 0) {
            return true;
        }
        try {
            Boolean reserved = requiresNew.execute(status -> {
                creditFacade.reserve(tenantId, partnerId, amount, currency);
                return Boolean.TRUE;
            });
            return Boolean.TRUE.equals(reserved);
        } catch (DomainException denied) {
            if (denied.errorCode() == ErrorCode.CREDIT_LIMIT_EXCEEDED) {
                return false;
            }
            throw denied;
        }
    }
}

package com.nexsys.marketplace.billing.api;

import com.nexsys.marketplace.billing.domain.InvoiceCreditPort;
import com.nexsys.marketplace.ordering.api.CreditFacade;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

@Component
public class OrderingInvoiceCreditAdapter implements InvoiceCreditPort {

    private final CreditFacade credit;

    public OrderingInvoiceCreditAdapter(CreditFacade credit) {
        this.credit = credit;
    }

    @Override
    public void settleInvoice(UUID tenantId, UUID partnerId, BigDecimal reservedForOrder, BigDecimal invoiceTotal,
                              String currency) {
        credit.settleInvoice(tenantId, partnerId, reservedForOrder, invoiceTotal, currency);
    }

    @Override
    public void applyPayment(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        credit.applyPayment(tenantId, partnerId, amount, currency);
    }
}

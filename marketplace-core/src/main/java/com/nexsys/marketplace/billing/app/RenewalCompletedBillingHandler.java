package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.InboxConsumer;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Consumer Billing de {@code RenewalCompleted} (WF-36): factura RENEWAL por el termino completo. */
@Component
public class RenewalCompletedBillingHandler extends InboxConsumer {

    public static final String CONSUMER = "billing.renewal-completed";

    private final SubscriptionBillingService billing;

    public RenewalCompletedBillingHandler(InboxRepository inbox, DeadLetterSink deadLetters,
                                          TransactionTemplate transactions, SubscriptionBillingService billing) {
        super(inbox, deadLetters, transactions);
        this.billing = billing;
    }

    @Override
    protected String consumer() {
        return CONSUMER;
    }

    @Override
    protected String eventType() {
        return "RenewalCompleted";
    }

    @Override
    protected int supportedVersion() {
        return 1;
    }

    @Override
    protected void handle(EventEnvelope event) {
        billing.onRenewalCompleted(event);
    }
}

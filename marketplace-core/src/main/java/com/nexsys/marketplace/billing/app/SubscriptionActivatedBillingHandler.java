package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.InboxConsumer;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Consumer Billing de {@code SubscriptionActivated} (WF-34/WF-31): factura inicial de la suscripcion. */
@Component
public class SubscriptionActivatedBillingHandler extends InboxConsumer {

    public static final String CONSUMER = "billing.subscription-activated";

    private final SubscriptionBillingService billing;

    public SubscriptionActivatedBillingHandler(InboxRepository inbox, DeadLetterSink deadLetters,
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
        return "SubscriptionActivated";
    }

    @Override
    protected int supportedVersion() {
        return 1;
    }

    @Override
    protected void handle(EventEnvelope event) {
        billing.onSubscriptionActivated(event);
    }
}

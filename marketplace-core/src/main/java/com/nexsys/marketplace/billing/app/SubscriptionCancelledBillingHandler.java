package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.InboxConsumer;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Consumer Billing de {@code SubscriptionCancelled} (WF-35): nota credito por el importe no consumido. */
@Component
public class SubscriptionCancelledBillingHandler extends InboxConsumer {

    public static final String CONSUMER = "billing.subscription-cancelled";

    private final SubscriptionBillingService billing;

    public SubscriptionCancelledBillingHandler(InboxRepository inbox, DeadLetterSink deadLetters,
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
        return "SubscriptionCancelled";
    }

    @Override
    protected int supportedVersion() {
        return 1;
    }

    @Override
    protected void handle(EventEnvelope event) {
        billing.onSubscriptionCancelled(event);
    }
}

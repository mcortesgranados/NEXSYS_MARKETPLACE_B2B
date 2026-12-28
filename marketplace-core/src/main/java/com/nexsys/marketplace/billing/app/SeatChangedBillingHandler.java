package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.inbox.app.InboxConsumer;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Consumer Billing de {@code SeatChanged} (WF-34): factura del delta positivo o nota credito del negativo. */
@Component
public class SeatChangedBillingHandler extends InboxConsumer {

    public static final String CONSUMER = "billing.seat-changed";

    private final SubscriptionBillingService billing;

    public SeatChangedBillingHandler(InboxRepository inbox, DeadLetterSink deadLetters,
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
        return "SeatChanged";
    }

    @Override
    protected int supportedVersion() {
        return 1;
    }

    @Override
    protected void handle(EventEnvelope event) {
        billing.onSeatChanged(event);
    }
}

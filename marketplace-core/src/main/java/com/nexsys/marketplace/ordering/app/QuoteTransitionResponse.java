package com.nexsys.marketplace.ordering.app;

import java.util.UUID;

public record QuoteTransitionResponse(String fromStatus, String toStatus, UUID actorId, String reason,
                                      String occurredAt) {
}

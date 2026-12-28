package com.nexsys.marketplace.logistics.domain;

/** Estados del RMA (WF-39): {@code REQUESTED -> APPROVED -> RECEIVED -> CLOSED | CREDITED}; alterno {@code REJECTED}. */
public enum RmaStatus {
    REQUESTED,
    APPROVED,
    REJECTED,
    RECEIVED,
    CLOSED,
    CREDITED
}

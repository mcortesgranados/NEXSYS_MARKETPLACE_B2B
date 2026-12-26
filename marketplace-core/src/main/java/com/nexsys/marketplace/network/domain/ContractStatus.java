package com.nexsys.marketplace.network.domain;

/** Estado de un contrato (WF-08): DRAFT -> ACTIVE -> SUSPENDED -> EXPIRED/TERMINATED. */
public enum ContractStatus {
    DRAFT,
    ACTIVE,
    SUSPENDED,
    EXPIRED,
    TERMINATED
}


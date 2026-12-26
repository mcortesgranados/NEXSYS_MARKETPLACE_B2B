package com.nexsys.marketplace.network.domain;

/** Estado de riesgo de credito de un partner (WF-07): BLOCKED impide confirmar ordenes. */
public enum PartnerRiskStatus {
    NORMAL,
    WATCH,
    BLOCKED
}


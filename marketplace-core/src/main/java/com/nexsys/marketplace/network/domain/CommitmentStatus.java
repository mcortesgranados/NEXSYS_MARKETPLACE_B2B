package com.nexsys.marketplace.network.domain;

/** Estado de un compromiso de contrato (WF-08): OPEN mientras no se alcanza el minimo, MET cuando se alcanza. */
public enum CommitmentStatus {
    OPEN,
    MET,
    MISSED,
    CLOSED
}


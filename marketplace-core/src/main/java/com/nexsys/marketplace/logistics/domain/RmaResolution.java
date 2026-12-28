package com.nexsys.marketplace.logistics.domain;

/** Que se hace con la mercancia devuelta: {@code RESTOCK} repone stock; {@code SCRAP} se da de baja y se acredita. */
public enum RmaResolution {
    RESTOCK,
    SCRAP
}

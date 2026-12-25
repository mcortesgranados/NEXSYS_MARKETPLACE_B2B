package com.nexsys.marketplace.ordering.domain;

/** Origen del cumplimiento de una linea: stock propio, envio directo del proveedor o aprovisionamiento. */
public enum FulfillmentType {
    STOCK,
    DROP_SHIP,
    PROVISIONING
}

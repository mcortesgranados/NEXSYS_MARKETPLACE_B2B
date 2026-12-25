package com.nexsys.marketplace.shared.inbox.app;

/** Resultado de entregar un evento a un consumidor con inbox (WF-30). */
public enum DeliveryOutcome {
    /** La fila del inbox se inserto y el manejador aplico el efecto en la misma transaccion. */
    PROCESSED,
    /** El mensaje ya se habia procesado (o derivado a DLQ) para este consumidor: no se repite el efecto. */
    DUPLICATE,
    /** El evento no se pudo procesar (tipo o version no soportados) y quedo derivado a la DLQ. */
    DEAD_LETTERED
}

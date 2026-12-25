package com.nexsys.marketplace.shared.audit;

/**
 * Puerto de registro de auditoria (WF-13). Su implementacion ({@code audit.app.AuditTrailService})
 * escribe {@code audit_event} en una transaccion propia para que el registro sobreviva al rollback de
 * la transaccion de negocio. En WF-14 la cadena de hash ({@code sequence}, {@code previousHash},
 * {@code hash}) se calcula detras de este mismo puerto, sin cambiar a los llamadores.
 */
public interface AuditRecorder {

    void record(AuditRecord record);
}

package com.nexsys.marketplace.shared.audit;

import java.util.Map;

/**
 * Datos de un comando o de su resultado que se sellan en la auditoria (WF-14). Devolver solo campos sin
 * secretos: el mapa se guarda en {@code before_json} / {@code after_json} y su SHA-256 en
 * {@code before_hash} / {@code after_hash}.
 */
public interface AuditPayload {

    Map<String, Object> auditPayload();
}

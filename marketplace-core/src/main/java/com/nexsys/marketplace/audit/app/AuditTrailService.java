package com.nexsys.marketplace.audit.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.audit.domain.AuditEvent;
import com.nexsys.marketplace.audit.domain.AuditRepository;
import com.nexsys.marketplace.shared.audit.AuditRecord;
import com.nexsys.marketplace.shared.audit.AuditRecorder;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Registro de auditoria (WF-13): inserta {@code audit_event} con el tenant del contexto.
 *
 * <p>Se escribe en una transaccion propia ({@code REQUIRES_NEW}) para que el evento sobreviva al
 * rollback de la transaccion de negocio: un intento denegado no tiene efectos de negocio, pero si
 * queda en la auditoria. Si la escritura falla se registra en el log de error y la denegacion sigue su
 * curso (la decision no depende de la auditoria). La cadena de hash ({@code sequence}, {@code hash}) la
 * añadira WF-14 detras de este mismo puerto.</p>
 */
@Service
public class AuditTrailService implements AuditRecorder {

    private static final Logger log = LoggerFactory.getLogger(AuditTrailService.class);
    /** Mismo valor que {@code CorrelationId.MDC_KEY}; se repite para que {@code audit.app} no dependa de {@code shared.api} (PKG-01). */
    private static final String CORRELATION_MDC_KEY = "correlationId";

    private final AuditRepository repository;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;

    public AuditTrailService(AuditRepository repository, PlatformTransactionManager transactionManager,
                             ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void record(AuditRecord record) {
        Optional<UUID> tenantId = TenantContextHolder.current();
        if (tenantId.isEmpty()) {
            log.warn("Auditoria sin tenant en el contexto: se descarta el evento {}", record.action());
            return;
        }
        AuditEvent event = AuditEvent.builder(UUID.randomUUID(), record.action(), record.resourceType(), Instant.now())
                .tenantId(tenantId.get())
                .actorId(record.actorId())
                .resourceId(record.resourceId())
                .correlationId(MDC.get(CORRELATION_MDC_KEY))
                .afterJson(toJson(record.after()))
                .build();
        try {
            transactions.executeWithoutResult(status -> repository.append(event));
        } catch (RuntimeException failure) {
            log.error("No se pudo registrar el evento de auditoria {}: {}", record.action(), failure.toString());
        }
    }

    private String toJson(Map<String, Object> after) {
        if (after == null || after.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(after);
        } catch (JsonProcessingException unreadable) {
            log.warn("El detalle de auditoria no se pudo serializar a JSON: {}", unreadable.getOriginalMessage());
            return null;
        }
    }
}

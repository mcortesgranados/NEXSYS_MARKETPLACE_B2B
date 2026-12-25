package com.nexsys.marketplace.audit.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.audit.domain.AuditChainHead;
import com.nexsys.marketplace.audit.domain.AuditChainHeadRepository;
import com.nexsys.marketplace.audit.domain.AuditEvent;
import com.nexsys.marketplace.audit.domain.AuditHash;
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
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Auditoria integra encadenada (WF-14, 05 §7.3): cada evento de un tenant recibe la siguiente
 * {@code sequence}, enlaza con el {@code hash} del anterior ({@code previous_hash}) y sella el contenido
 * con {@code hash = SHA-256(previous_hash ‖ tenant_id ‖ occurred_at ‖ actor_id ‖ action ‖ resource_type ‖
 * resource_id ‖ before_hash ‖ after_hash ‖ correlation_id)} ({@link AuditHash}).
 *
 * <p>La cabeza {@code audit_chain_head} se lee con bloqueo pesimista dentro de la transaccion del
 * append, de modo que los eventos concurrentes del mismo tenant se serializan sin huecos ni
 * bifurcaciones. La escritura va en una transaccion propia ({@code REQUIRES_NEW}) para sobrevivir al
 * rollback de la transaccion de negocio. Si dos transacciones crean la cabeza a la vez, una choca con la
 * PK y se reintenta una vez. Un fallo definitivo se registra en el log de error y no interrumpe la
 * operacion llamadora.</p>
 */
@Service
public class AuditChainService implements AuditRecorder {

    private static final Logger log = LoggerFactory.getLogger(AuditChainService.class);
    /** Mismo valor que {@code CorrelationId.MDC_KEY}; se repite para que {@code audit.app} no dependa de {@code shared.api} (PKG-01). */
    private static final String CORRELATION_MDC_KEY = "correlationId";

    private final AuditRepository repository;
    private final AuditChainHeadRepository heads;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;

    public AuditChainService(AuditRepository repository, AuditChainHeadRepository heads,
                             PlatformTransactionManager transactionManager, ObjectMapper objectMapper) {
        this.repository = repository;
        this.heads = heads;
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
        try {
            transactions.executeWithoutResult(status -> appendChained(tenantId.get(), record));
        } catch (RuntimeException firstFailure) {
            // Reintento unico: dos transacciones pueden crear audit_chain_head a la vez y una choca con la PK.
            try {
                transactions.executeWithoutResult(status -> appendChained(tenantId.get(), record));
            } catch (RuntimeException secondFailure) {
                log.error("No se pudo registrar el evento de auditoria {}: {}",
                        record.action(), secondFailure.toString());
            }
        }
    }

    private void appendChained(UUID tenantId, AuditRecord record) {
        Instant occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String beforeJson = toJson(record.before());
        String afterJson = toJson(record.after());
        String beforeHash = beforeJson == null ? null : AuditHash.sha256Hex(beforeJson);
        String afterHash = afterJson == null ? null : AuditHash.sha256Hex(afterJson);
        String correlationId = MDC.get(CORRELATION_MDC_KEY);

        AuditChainHead head = heads.lockByTenantId(tenantId)
                .orElseGet(() -> heads.save(AuditChainHead.start(tenantId)));
        long sequence = head.getLastSequence() + 1L;
        String previousHash = head.getLastHash();
        String hash = AuditHash.chain(previousHash, tenantId, occurredAt, record.actorId(), record.action(),
                record.resourceType(), record.resourceId(), beforeHash, afterHash, correlationId);

        AuditEvent event = AuditEvent.builder(UUID.randomUUID(), record.action(), record.resourceType(), occurredAt)
                .tenantId(tenantId)
                .actorId(record.actorId())
                .resourceId(record.resourceId())
                .beforeJson(beforeJson)
                .afterJson(afterJson)
                .correlationId(correlationId)
                .sequence(sequence)
                .hash(hash)
                .previousHash(previousHash)
                .beforeHash(beforeHash)
                .afterHash(afterHash)
                .build();
        repository.append(event);
        head.advance(sequence, hash);
        heads.save(head);
    }

    private String toJson(Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException unreadable) {
            log.warn("El detalle de auditoria no se pudo serializar a JSON: {}", unreadable.getOriginalMessage());
            return null;
        }
    }
}

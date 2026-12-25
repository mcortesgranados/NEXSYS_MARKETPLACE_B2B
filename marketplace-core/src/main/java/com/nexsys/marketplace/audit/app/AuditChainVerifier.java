package com.nexsys.marketplace.audit.app;

import com.nexsys.marketplace.audit.domain.AuditChainHead;
import com.nexsys.marketplace.audit.domain.AuditChainHeadRepository;
import com.nexsys.marketplace.audit.domain.AuditEvent;
import com.nexsys.marketplace.audit.domain.AuditHash;
import com.nexsys.marketplace.audit.domain.AuditRepository;
import com.nexsys.marketplace.audit.domain.AuditVerification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Verificador de la cadena de auditoria de un tenant (WF-14, 05 §7.3): recalcula cada {@code hash} con
 * {@link AuditHash}, comprueba que las secuencias sean 1..N sin huecos y que {@code previous_hash} enlace
 * con el evento anterior, y contrasta el ultimo evento con {@code audit_chain_head} ({@code last_sequence}
 * y {@code last_hash}). Un {@code UPDATE} directo en {@code audit_event} (por ejemplo con el rol
 * administrador, que los triggers no frenan si se desactiva) deja de cuadrar.
 *
 * <p>Limite de truncamiento declarado: si alguien borrase los ultimos eventos y rebobinase la cabeza, la
 * verificacion local no lo veria; por eso el trigger de V8_2 impide rebobinar y la exportacion WORM/SIEM
 * es la prueba externa (05 §7.3).</p>
 */
@Service
public class AuditChainVerifier {

    private final AuditRepository repository;
    private final AuditChainHeadRepository heads;

    public AuditChainVerifier(AuditRepository repository, AuditChainHeadRepository heads) {
        this.repository = repository;
        this.heads = heads;
    }

    @Transactional(readOnly = true)
    public AuditVerification verify(UUID tenantId) {
        Instant now = Instant.now();
        List<AuditEvent> events = repository.findChain(tenantId);
        AuditChainHead head = heads.findByTenantId(tenantId).orElse(null);
        long headSequence = head == null ? 0L : head.getLastSequence();
        String headHash = head == null ? null : head.getLastHash();

        long expectedSequence = 1L;
        String previousHash = null;
        long checked = 0L;
        for (AuditEvent event : events) {
            long sequence = event.getSequence();
            if (sequence != expectedSequence) {
                return AuditVerification.broken(checked, checked, headSequence, sequence,
                        AuditVerification.SEQUENCE_GAP, now);
            }
            if (!Objects.equals(event.getPreviousHash(), previousHash)) {
                return AuditVerification.broken(checked, checked, headSequence, sequence,
                        AuditVerification.LINK_MISMATCH, now);
            }
            String recomputed = AuditHash.chain(previousHash, tenantId, event.getOccurredAt(), event.getActorId(),
                    event.getAction(), event.getResourceType(), event.getResourceId(),
                    event.getBeforeHash(), event.getAfterHash(), event.getCorrelationId());
            if (!recomputed.equals(event.getHash())) {
                return AuditVerification.broken(checked, checked, headSequence, sequence,
                        AuditVerification.HASH_MISMATCH, now);
            }
            previousHash = event.getHash();
            expectedSequence++;
            checked++;
        }
        if (headSequence != checked || !Objects.equals(headHash, previousHash)) {
            return AuditVerification.broken(checked, checked, headSequence, checked + 1L,
                    AuditVerification.HEAD_MISMATCH, now);
        }
        return AuditVerification.valid(checked, checked, headSequence, now);
    }
}

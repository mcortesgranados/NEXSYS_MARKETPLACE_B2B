package com.nexsys.marketplace.integration.app;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import com.nexsys.marketplace.shared.outbox.domain.OutboxRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

/**
 * Replay manual de un evento del outbox en {@code FAILED} (WF-30,
 * {@code POST /api/v1/integrations/outbox/{id}/replay}). El evento vuelve a {@code PENDING} con el
 * mismo {@code eventId}; el relay lo publica en su siguiente ciclo con la misma clave de particion y el
 * consumidor lo reconoce por {@code messageId} (si ya lo habia procesado, el inbox lo descarta).
 *
 * <p>La busqueda corre bajo RLS con el tenant de la solicitud: un evento de otro tenant responde 404 y
 * uno que no esta en {@code FAILED} responde 409 {@code ILLEGAL_STATE_TRANSITION}. Los eventos de
 * plataforma con {@code tenant_id NULL} no son visibles para el rol de aplicacion; su replay
 * administrativo queda para WF-12/WF-40.</p>
 */
@Service
public class OutboxReplayService {

    private final OutboxRepository outbox;
    private final TransactionTemplate transactions;

    public OutboxReplayService(OutboxRepository outbox, TransactionTemplate transactions) {
        this.outbox = outbox;
        this.transactions = transactions;
    }

    public OutboxEventResponse replay(UUID eventId) {
        if (TenantContextHolder.current().isEmpty()) {
            throw new DomainException(ErrorCode.FORBIDDEN, "La solicitud no tiene un tenant autenticado");
        }
        return transactions.execute(status -> {
            OutboxEvent event = outbox.findById(eventId)
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Evento de outbox no encontrado: " + eventId));
            event.replay(Instant.now());
            return OutboxEventResponse.from(outbox.save(event));
        });
    }
}

package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.Quote;
import com.nexsys.marketplace.ordering.domain.QuoteApproval;
import com.nexsys.marketplace.ordering.domain.QuoteApprovalRepository;
import com.nexsys.marketplace.ordering.domain.QuoteRepository;
import com.nexsys.marketplace.ordering.domain.QuoteStatus;
import com.nexsys.marketplace.ordering.domain.QuoteTransition;
import com.nexsys.marketplace.ordering.domain.QuoteTransitionRepository;
import com.nexsys.marketplace.ordering.domain.QuoteVersion;
import com.nexsys.marketplace.ordering.domain.QuoteVersionRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ciclo de vida de la cotizacion (WF-24): DRAFT -> PENDING_APPROVAL -> APPROVED -> SENT -> ACCEPTED
 * (-> CONVERTED en WF-25), con REJECTED, EXPIRED y CANCELLED. Cada comando deja una fila append-only en
 * quote_transition, escribe su evento en el outbox y se audita. Aprobar guarda quote_approval(APPROVED)
 * sobre la version vigente y emite la version N+1 recalculada (la N queda SUPERSEDED e intacta); rechazar
 * guarda quote_approval(REJECTED) y deja la cotizacion REJECTED. Aceptar una cotizacion SENT cuya
 * vigencia ya paso es 409 QUOTE_EXPIRED sin cambiar el estado. expire-quotes (cada 15 min) vence las
 * vivas cuya vigencia paso y es idempotente.
 */
@Service
public class QuoteLifecycleService {

    private static final List<QuoteStatus> OPEN_STATUSES = List.of(QuoteStatus.DRAFT, QuoteStatus.PENDING_APPROVAL,
            QuoteStatus.APPROVED, QuoteStatus.SENT);

    private final QuoteRepository quotes;
    private final QuoteVersionRepository versions;
    private final QuoteTransitionRepository transitions;
    private final QuoteApprovalRepository approvals;
    private final QuoteService quoteService;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public QuoteLifecycleService(QuoteRepository quotes, QuoteVersionRepository versions,
                                 QuoteTransitionRepository transitions, QuoteApprovalRepository approvals,
                                 QuoteService quoteService, OutboxWriter outboxWriter, Clock clock) {
        this.quotes = quotes;
        this.versions = versions;
        this.transitions = transitions;
        this.approvals = approvals;
        this.quoteService = quoteService;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "QuoteSubmittedForApproval", resourceType = "Quote")
    public QuoteResponse requestApproval(UUID quoteId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Quote quote = load(tenantId, quoteId);
        String from = quote.getStatus().name();
        quote.requestApproval();
        return save(tenantId, quote, from, null, actorId, null);
    }

    @Transactional
    @Audited(action = "QuoteApproved", resourceType = "Quote")
    public QuoteResponse approve(UUID quoteId, QuoteDecisionRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Quote quote = load(tenantId, quoteId);
        QuoteVersion current = latest(tenantId, quoteId);
        if (approvals.findByTenantIdAndVersionId(tenantId, current.getId()).isPresent()) {
            throw new DomainException(ErrorCode.CONFLICT, "La version ya tiene una decision de aprobacion");
        }
        String from = quote.getStatus().name();
        quote.approve();
        QuoteApproval approval = approvals.save(QuoteApproval.decide(tenantId, quoteId, current.getId(),
                QuoteApproval.Decision.APPROVED, actorId, request == null ? null : request.reason(), now));
        transitions.save(QuoteTransition.record(tenantId, quoteId, from, quote.getStatus().name(), actorId,
                request == null ? null : request.reason(), now));
        // Version N+1 recalculada: la vigente queda SUPERSEDED e intacta.
        QuoteResponse next = quoteService.newVersion(quoteId, null, actorId);
        Map<String, Object> payload = payload(quote, next.versionNumber());
        payload.put("previousVersionNumber", current.getVersionNumber());
        payload.put("approvalId", approval.getId().toString());
        payload.put("total", next.total());
        payload.put("snapshotHash", next.snapshotHash());
        outboxWriter.append(tenantId, "Quote", quote.getId(), "QuoteApproved", next.versionNumber(), payload);
        return next;
    }

    @Transactional
    @Audited(action = "QuoteRejected", resourceType = "Quote")
    public QuoteResponse reject(UUID quoteId, QuoteDecisionRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Quote quote = load(tenantId, quoteId);
        QuoteVersion current = latest(tenantId, quoteId);
        if (approvals.findByTenantIdAndVersionId(tenantId, current.getId()).isPresent()) {
            throw new DomainException(ErrorCode.CONFLICT, "La version ya tiene una decision de aprobacion");
        }
        String from = quote.getStatus().name();
        String reason = request == null || request.reason() == null || request.reason().isBlank()
                ? "Rechazada" : request.reason();
        quote.reject();
        QuoteApproval approval = approvals.save(QuoteApproval.decide(tenantId, quoteId, current.getId(),
                QuoteApproval.Decision.REJECTED, actorId, reason, now));
        transitions.save(QuoteTransition.record(tenantId, quoteId, from, quote.getStatus().name(), actorId, reason, now));
        Map<String, Object> payload = payload(quote, current.getVersionNumber());
        payload.put("approvalId", approval.getId().toString());
        payload.put("reason", reason);
        outboxWriter.append(tenantId, "Quote", quote.getId(), "QuoteRejected", current.getVersionNumber(), payload);
        return quoteService.get(quoteId);
    }

    @Transactional
    @Audited(action = "QuoteSent", resourceType = "Quote")
    public QuoteResponse send(UUID quoteId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Quote quote = load(tenantId, quoteId);
        String from = quote.getStatus().name();
        quote.send();
        QuoteResponse response = save(tenantId, quote, from, null, actorId, "QuoteSent");
        return response;
    }

    @Transactional
    @Audited(action = "QuoteAccepted", resourceType = "Quote")
    public QuoteResponse accept(UUID quoteId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Quote quote = load(tenantId, quoteId);
        QuoteVersion current = latest(tenantId, quoteId);
        String from = quote.getStatus().name();
        quote.accept(current.getValidUntil(), now);
        return save(tenantId, quote, from, null, actorId, "QuoteAccepted");
    }

    @Transactional
    @Audited(action = "QuoteCancelled", resourceType = "Quote")
    public QuoteResponse cancel(UUID quoteId, QuoteDecisionRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Quote quote = load(tenantId, quoteId);
        String from = quote.getStatus().name();
        quote.cancel();
        return save(tenantId, quote, from, request == null ? null : request.reason(), actorId, "QuoteCancelled");
    }

    @Transactional(readOnly = true)
    public List<QuoteTransitionResponse> transitions(UUID quoteId) {
        UUID tenantId = TenantContextHolder.require();
        load(tenantId, quoteId);
        return transitions.findByTenantIdAndQuoteIdOrderByOccurredAtAsc(tenantId, quoteId).stream()
                .map(t -> new QuoteTransitionResponse(t.getFromStatus(), t.getToStatus(), t.getActorId(),
                        t.getReason(), t.getOccurredAt().toString()))
                .toList();
    }

    /** Job expire-quotes: vence las cotizaciones vivas con vigencia pasada; idempotente. */
    @Transactional
    public int expireDue(int limit) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        int expired = 0;
        for (Quote quote : quotes.findByTenantIdAndStatusInOrderByCreatedAtAsc(tenantId, OPEN_STATUSES).stream()
                .limit(limit).toList()) {
            QuoteVersion current = latest(tenantId, quote.getId());
            String from = quote.getStatus().name();
            if (!quote.expireIfDue(current.getValidUntil(), now)) {
                continue;
            }
            quotes.save(quote);
            transitions.save(QuoteTransition.record(tenantId, quote.getId(), from, quote.getStatus().name(), null,
                    "Vigencia vencida", now));
            outboxWriter.append(tenantId, "Quote", quote.getId(), "QuoteExpired", quote.getCurrentVersion(),
                    payload(quote, quote.getCurrentVersion()));
            expired++;
        }
        return expired;
    }

    private QuoteResponse save(UUID tenantId, Quote quote, String from, String reason, UUID actorId, String event) {
        Instant now = clock.instant();
        Quote saved = quotes.save(quote);
        transitions.save(QuoteTransition.record(tenantId, saved.getId(), from, saved.getStatus().name(), actorId,
                reason, now));
        if (event != null) {
            outboxWriter.append(tenantId, "Quote", saved.getId(), event, saved.getCurrentVersion(),
                    payload(saved, saved.getCurrentVersion()));
        }
        return quoteService.get(saved.getId());
    }

    private Map<String, Object> payload(Quote quote, int versionNumber) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("quoteId", quote.getId().toString());
        payload.put("quoteNumber", quote.getNumber());
        payload.put("versionNumber", versionNumber);
        payload.put("partnerId", quote.getPartnerId().toString());
        payload.put("currency", quote.getCurrency());
        payload.put("status", quote.getStatus().name());
        return payload;
    }

    private Quote load(UUID tenantId, UUID quoteId) {
        return quotes.findByTenantIdAndId(tenantId, quoteId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Cotizacion no encontrada"));
    }

    private QuoteVersion latest(UUID tenantId, UUID quoteId) {
        return versions.findLatest(tenantId, quoteId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Version no encontrada"));
    }
}

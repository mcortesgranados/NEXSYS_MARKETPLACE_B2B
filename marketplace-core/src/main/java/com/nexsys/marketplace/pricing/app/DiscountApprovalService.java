package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.DiscountApproval;
import com.nexsys.marketplace.pricing.domain.DiscountApprovalRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Aprobaciones de descuento (WF-17): aprobar o rechazar una solicitud {@code PENDING}; escribir el evento
 * ({@code DiscountApproved}/{@code DiscountRejected}) en el outbox y auditar ({@code @Audited}). Una
 * solicitud ya decidida es {@code 409 ILLEGAL_STATE_TRANSITION}.
 */
@Service
public class DiscountApprovalService {

    private final DiscountApprovalRepository approvals;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public DiscountApprovalService(DiscountApprovalRepository approvals, OutboxWriter outboxWriter, Clock clock) {
        this.approvals = approvals;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DiscountApprovalResponse get(UUID id) {
        return DiscountApprovalResponse.from(load(id));
    }

    @Transactional
    @Audited(action = "DiscountApproved", resourceType = "DiscountApproval")
    public DiscountApprovalResponse approve(UUID id, DiscountApprovalDecisionRequest request, UUID actorId) {
        DiscountApproval approval = load(id);
        approval.approve(actorId, request == null ? null : request.reason(), clock.instant());
        return decide(approval, "DiscountApproved");
    }

    @Transactional
    @Audited(action = "DiscountRejected", resourceType = "DiscountApproval")
    public DiscountApprovalResponse reject(UUID id, DiscountApprovalDecisionRequest request, UUID actorId) {
        DiscountApproval approval = load(id);
        approval.reject(actorId, request == null ? null : request.reason(), clock.instant());
        return decide(approval, "DiscountRejected");
    }

    private DiscountApprovalResponse decide(DiscountApproval approval, String eventType) {
        DiscountApproval saved = approvals.save(approval);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("approvalId", saved.getId().toString());
        payload.put("priceCalculationId", saved.getPriceCalculationId().toString());
        payload.put("status", saved.getStatus().name());
        payload.put("requestedDiscountPercent", saved.getRequestedDiscountPercent().toPlainString());
        payload.put("allowedDiscountPercent", saved.getAllowedDiscountPercent().toPlainString());
        payload.put("decidedBy", String.valueOf(saved.getDecidedBy()));
        payload.put("reason", saved.getReason());
        outboxWriter.append(saved.getTenantId(), "DiscountApproval", saved.getId(), eventType, 1, payload);
        return DiscountApprovalResponse.from(saved);
    }

    private DiscountApproval load(UUID id) {
        UUID tenantId = TenantContextHolder.require();
        return approvals.findById(tenantId, id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Solicitud de aprobacion no encontrada"));
    }
}

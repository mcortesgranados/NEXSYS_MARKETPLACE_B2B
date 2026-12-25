package com.nexsys.marketplace.audit.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.audit.domain.AuditRepository;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.domain.PageResult;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Consulta paginada de la auditoria del tenant (WF-14): {@code GET /api/v1/audit-events} con filtros
 * opcionales por {@code resourceType} y {@code resourceId}. La pagina se acota a 200 elementos
 * (05 §7.4) y el tenant sale siempre del token.
 */
@Service
public class AuditQueryService {

    public static final int MAX_PAGE_SIZE = 200;

    private final AuditRepository repository;
    private final ObjectMapper objectMapper;

    public AuditQueryService(AuditRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public PageResult<AuditEventResponse> search(String resourceType, UUID resourceId, int page, int size) {
        UUID tenantId = TenantContextHolder.require();
        if (page < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "page debe ser mayor o igual que 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "size debe estar entre 1 y " + MAX_PAGE_SIZE);
        }
        String type = resourceType == null || resourceType.isBlank() ? null : resourceType.trim();
        return repository.search(tenantId, type, resourceId, page, size)
                .map(event -> AuditEventResponse.from(event, objectMapper));
    }
}

package com.nexsys.marketplace.audit.api;

import com.nexsys.marketplace.audit.app.AuditChainVerifier;
import com.nexsys.marketplace.audit.app.AuditEventResponse;
import com.nexsys.marketplace.audit.app.AuditQueryService;
import com.nexsys.marketplace.audit.app.AuditVerificationResponse;
import com.nexsys.marketplace.shared.api.PageResponse;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Auditoria del tenant (WF-14): verificacion de la cadena de hash y consulta de eventos.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Auditoria", description = "Cadena de auditoria del tenant: verificacion y consulta")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {

    private static final String PROBLEM = "application/problem+json";

    private final AuditChainVerifier verifier;
    private final AuditQueryService queryService;

    public AuditController(AuditChainVerifier verifier, AuditQueryService queryService) {
        this.verifier = verifier;
        this.queryService = queryService;
    }

    @PostMapping("/audit/verify")
    @RequiresPolicy(resource = "audit", action = "verify")
    @Operation(operationId = "verifyAuditChain", summary = "Verifica la cadena de auditoria del tenant",
            description = "Recalcula la cadena de hash del tenant (sequence, previous_hash y hash) y la contrasta con audit_chain_head. valid=false con brokenSequence y reason cuando un evento fue alterado, falta o la cabeza no cuadra.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Resultado de la verificacion",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuditVerificationResponse.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public AuditVerificationResponse verify() {
        return AuditVerificationResponse.from(verifier.verify(TenantContextHolder.require()));
    }

    @GetMapping("/audit-events")
    @RequiresPolicy(resource = "audit", action = "read")
    @Operation(operationId = "listAuditEvents", summary = "Lista los eventos de auditoria del tenant",
            description = "Paginado (page, size <= 200), del mas reciente al mas antiguo; filtros opcionales resourceType y resourceId.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pagina de eventos de auditoria",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuditEventResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: page o size fuera de rango",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PageResponse<AuditEventResponse> list(@RequestParam(required = false) String resourceType,
                                                 @RequestParam(required = false) UUID resourceId,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "50") int size) {
        return PageResponse.from(queryService.search(resourceType, resourceId, page, size), event -> event);
    }
}

package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.DiscountApprovalDecisionRequest;
import com.nexsys.marketplace.pricing.app.DiscountApprovalResponse;
import com.nexsys.marketplace.pricing.app.DiscountApprovalService;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Aprobaciones de descuento (WF-17): consultar, aprobar o rechazar. Deciden ADMIN y SALES_MANAGER con
 * {@code discount:approve}; una solicitud ya decidida es {@code 409 ILLEGAL_STATE_TRANSITION}.
 */
@RestController
@RequestMapping("/api/v1/discount-approvals")
@Tag(name = "Descuentos", description = "Politicas de descuento y aprobaciones (WF-17)")
public class DiscountApprovalController {

    private static final String PROBLEM = "application/problem+json";

    private final DiscountApprovalService discountApprovalService;

    public DiscountApprovalController(DiscountApprovalService discountApprovalService) {
        this.discountApprovalService = discountApprovalService;
    }

    @GetMapping("/{id}")
    @RequiresPolicy(resource = "discount", action = "approve")
    @Operation(operationId = "getDiscountApproval", summary = "Consulta una solicitud de aprobacion de descuento")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Solicitud",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DiscountApprovalResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public DiscountApprovalResponse get(@PathVariable UUID id) {
        return discountApprovalService.get(id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'SALES_MANAGER')")
    @RequiresPolicy(resource = "discount", action = "approve")
    @Operation(operationId = "approveDiscount", summary = "Aprueba una solicitud de descuento PENDING",
            description = "Pasa la solicitud a APPROVED, escribe DiscountApproved en el outbox y audita. Si ya fue decidida: "
                    + "409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Solicitud aprobada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DiscountApprovalResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public DiscountApprovalResponse approve(@PathVariable UUID id,
                                            @Valid @RequestBody(required = false) DiscountApprovalDecisionRequest request) {
        return discountApprovalService.approve(id, request, ActorId.current());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('ADMIN', 'SALES_MANAGER')")
    @RequiresPolicy(resource = "discount", action = "approve")
    @Operation(operationId = "rejectDiscount", summary = "Rechaza una solicitud de descuento PENDING",
            description = "Pasa la solicitud a REJECTED con motivo, escribe DiscountRejected en el outbox y audita. Si ya fue "
                    + "decidida: 409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Solicitud rechazada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DiscountApprovalResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public DiscountApprovalResponse reject(@PathVariable UUID id,
                                           @Valid @RequestBody(required = false) DiscountApprovalDecisionRequest request) {
        return discountApprovalService.reject(id, request, ActorId.current());
    }
}

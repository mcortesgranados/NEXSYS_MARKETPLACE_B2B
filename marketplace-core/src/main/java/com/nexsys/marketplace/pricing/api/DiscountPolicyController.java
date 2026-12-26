package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.CreateDiscountPolicyRequest;
import com.nexsys.marketplace.pricing.app.DiscountPolicyResponse;
import com.nexsys.marketplace.pricing.app.DiscountPolicyService;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Politicas de descuento (WF-17): tope y umbral de aprobacion por rol, partner y/o fabricante. */
@RestController
@RequestMapping("/api/v1/discount-policies")
@Tag(name = "Descuentos", description = "Politicas de descuento y aprobaciones (WF-17)")
public class DiscountPolicyController {

    private static final String PROBLEM = "application/problem+json";

    private final DiscountPolicyService discountPolicyService;

    public DiscountPolicyController(DiscountPolicyService discountPolicyService) {
        this.discountPolicyService = discountPolicyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'SALES_MANAGER')")
    @RequiresPolicy(resource = "pricing", action = "write")
    @Operation(operationId = "createDiscountPolicy", summary = "Define una politica de descuento",
            description = "Tope maximo de descuento (0..100) y umbral de aprobacion (0..tope), acotados por rol, partner y/o "
                    + "fabricante (nulos = cualquiera). El tope efectivo del calculo es el minimo de las politicas que cubren "
                    + "actor, partner y fabricante; sin politica aplicable no hay tope distinto de 100 % ni aprobacion.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Politica creada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DiscountPolicyResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public DiscountPolicyResponse create(@Valid @RequestBody CreateDiscountPolicyRequest request) {
        return discountPolicyService.create(request, ActorId.current());
    }

    @GetMapping
    @RequiresPolicy(resource = "pricing", action = "read")
    @Operation(operationId = "listDiscountPolicies", summary = "Lista las politicas de descuento activas del tenant")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Politicas activas"),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<DiscountPolicyResponse> list() {
        return discountPolicyService.list();
    }
}

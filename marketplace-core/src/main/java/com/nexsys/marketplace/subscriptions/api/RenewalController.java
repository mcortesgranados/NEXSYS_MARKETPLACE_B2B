package com.nexsys.marketplace.subscriptions.api;

import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.api.Idempotent;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import com.nexsys.marketplace.subscriptions.app.RenewalResponse;
import com.nexsys.marketplace.subscriptions.app.RenewalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/renewals")
@Tag(name = "Subscriptions", description = "Renovaciones de suscripcion (WF-36)")
public class RenewalController {

    private static final String PROBLEM = "application/problem+json";

    private final RenewalService renewalService;

    public RenewalController(RenewalService renewalService) {
        this.renewalService = renewalService;
    }

    @PostMapping("/{id}/quote")
    @RequiresPolicy(resource = "renewal", action = "write")
    @Operation(operationId = "quoteRenewal", summary = "Cotiza la renovacion con Pricing vigente",
            description = "SCHEDULED -> QUOTED con el precio del termino completo; emite RenewalQuoted. Si ya estaba cotizada devuelve la misma cotizacion.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Renovacion cotizada"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "PRICE_NOT_FOUND | FX_RATE_UNAVAILABLE", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RenewalResponse quote(@PathVariable UUID id) {
        return renewalService.quote(id, ActorId.current());
    }

    @PostMapping("/{id}/confirm")
    @Idempotent
    @RequiresPolicy(resource = "renewal", action = "write")
    @Operation(operationId = "confirmRenewal", summary = "Confirma el pago de la renovacion y extiende la suscripcion",
            description = "Exige Idempotency-Key. Pide cupo al libro de credito de Ordering: con cupo pasa a RENEWED, extiende la vigencia y emite RenewalCompleted (Billing factura el termino completo); sin cupo queda LAPSED con RenewalLapsed y la suscripcion no cambia.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Renovacion confirmada o vencida (LAPSED)"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED | IDEMPOTENCY_KEY_REQUIRED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | IDEMPOTENCY_IN_PROGRESS", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RenewalResponse confirm(@PathVariable UUID id) {
        return renewalService.confirm(id, ActorId.current());
    }
}

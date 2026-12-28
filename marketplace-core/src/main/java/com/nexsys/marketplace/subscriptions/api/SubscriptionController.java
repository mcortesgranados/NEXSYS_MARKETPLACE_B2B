package com.nexsys.marketplace.subscriptions.api;

import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.api.Idempotent;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import com.nexsys.marketplace.subscriptions.app.CancelSubscriptionRequest;
import com.nexsys.marketplace.subscriptions.app.ChangeSeatsRequest;
import com.nexsys.marketplace.subscriptions.app.CreateSubscriptionRequest;
import com.nexsys.marketplace.subscriptions.app.EntitlementResponse;
import com.nexsys.marketplace.subscriptions.app.RenewalResponse;
import com.nexsys.marketplace.subscriptions.app.RenewalService;
import com.nexsys.marketplace.subscriptions.app.RevokeEntitlementRequest;
import com.nexsys.marketplace.subscriptions.app.ScheduleRenewalRequest;
import com.nexsys.marketplace.subscriptions.app.SeatChangeResponse;
import com.nexsys.marketplace.subscriptions.app.SubscriptionResponse;
import com.nexsys.marketplace.subscriptions.app.SubscriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/subscriptions")
@Tag(name = "Subscriptions", description = "Suscripciones, asientos, entitlement y aprovisionamiento (WF-34, WF-35, WF-37)")
public class SubscriptionController {

    private static final String PROBLEM = "application/problem+json";

    private final SubscriptionService subscriptionService;
    private final RenewalService renewalService;

    public SubscriptionController(SubscriptionService subscriptionService, RenewalService renewalService) {
        this.subscriptionService = subscriptionService;
        this.renewalService = renewalService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Idempotent
    @RequiresPolicy(resource = "subscription", action = "write")
    @Operation(operationId = "createSubscription", summary = "Crea una suscripcion y pide su aprovisionamiento",
            description = "Exige Idempotency-Key. Nace en DRAFT y pasa a PROVISIONING con ProvisioningRequested en el outbox; no se factura hasta ACTIVE.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Suscripcion creada en PROVISIONING"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED | IDEMPOTENCY_KEY_REQUIRED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "IDEMPOTENCY_IN_PROGRESS", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SubscriptionResponse create(@Valid @RequestBody CreateSubscriptionRequest request) {
        return subscriptionService.create(request, ActorId.current());
    }

    @GetMapping("/{id}")
    @RequiresPolicy(resource = "subscription", action = "read")
    @Operation(operationId = "getSubscription", summary = "Consulta una suscripcion por id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Suscripcion encontrada"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SubscriptionResponse get(@PathVariable UUID id) {
        return subscriptionService.get(id);
    }

    @GetMapping("/{id}/entitlement")
    @RequiresPolicy(resource = "subscription", action = "read")
    @Operation(operationId = "getSubscriptionEntitlement", summary = "Consulta el entitlement recibido del fabricante")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Entitlement de la suscripcion"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public EntitlementResponse entitlement(@PathVariable UUID id) {
        return subscriptionService.getEntitlement(id);
    }

    @PostMapping("/{id}/activate")
    @RequiresPolicy(resource = "subscription", action = "write")
    @Operation(operationId = "activateSubscription", summary = "Activa la suscripcion si el entitlement cuadra",
            description = "Exige entitlement recibido con asientos iguales a la cantidad de la suscripcion: 409 ENTITLEMENT_MISSING o ENTITLEMENT_MISMATCH. Al activar emite SubscriptionActivated y Billing factura la suscripcion.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Suscripcion activada"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ENTITLEMENT_MISSING | ENTITLEMENT_MISMATCH | ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SubscriptionResponse activate(@PathVariable UUID id) {
        return subscriptionService.activateSubscription(id, ActorId.current());
    }

    @PostMapping("/{id}/seat-changes")
    @ResponseStatus(HttpStatus.CREATED)
    @Idempotent
    @RequiresPolicy(resource = "subscription", action = "write")
    @Operation(operationId = "changeSubscriptionSeats", summary = "Cambia los asientos con prorrateo ACT/365",
            description = "Exige Idempotency-Key; el seatChangeId del cuerpo es la clave de negocio: repetirlo devuelve el mismo cambio. 422 SEAT_QUANTITY_NEGATIVE si la cantidad quedaria negativa; 409 ILLEGAL_STATE_TRANSITION si la suscripcion no esta ACTIVE o PAST_DUE. Emite SeatChanged.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Cambio de asientos aplicado"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED | IDEMPOTENCY_KEY_REQUIRED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | IDEMPOTENCY_IN_PROGRESS", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "SEAT_QUANTITY_NEGATIVE | IDEMPOTENCY_KEY_REUSED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SeatChangeResponse changeSeats(@PathVariable UUID id, @Valid @RequestBody ChangeSeatsRequest request) {
        return subscriptionService.changeSeats(id, request, ActorId.current());
    }

    @PostMapping("/{id}/cancel")
    @RequiresPolicy(resource = "subscription", action = "cancel")
    @Operation(operationId = "cancelSubscription", summary = "Cancela la suscripcion dentro de la ventana",
            description = "Desde ACTIVE, PAST_DUE o SUSPENDED solo hasta 30 dias antes del fin de vigencia (409 CANCELLATION_WINDOW_CLOSED). Emite SubscriptionCancelled con el importe no consumido para la nota credito.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Suscripcion cancelada"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CANCELLATION_WINDOW_CLOSED | ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SubscriptionResponse cancel(@PathVariable UUID id, @Valid @RequestBody(required = false) CancelSubscriptionRequest request) {
        return subscriptionService.cancel(id, request == null ? CancelSubscriptionRequest.EMPTY : request, ActorId.current());
    }

    @PostMapping("/{id}/provisioning/retry")
    @RequiresPolicy(resource = "subscription", action = "write")
    @Operation(operationId = "retrySubscriptionProvisioning", summary = "Reintenta el aprovisionamiento desde PROVISIONING_FAILED",
            description = "Vuelve a PROVISIONING, reinicia los 5 intentos y reemite ProvisioningRequested.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Aprovisionamiento reanudado"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SubscriptionResponse retryProvisioning(@PathVariable UUID id) {
        return subscriptionService.retryProvisioning(id, ActorId.current());
    }

    @PostMapping("/{id}/provisioning/cancel")
    @RequiresPolicy(resource = "subscription", action = "write")
    @Operation(operationId = "cancelSubscriptionProvisioning", summary = "Cancela el aprovisionamiento sin facturar",
            description = "Solo desde DRAFT, PROVISIONING o PROVISIONING_FAILED; deja CANCELLED sin factura.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Aprovisionamiento cancelado"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SubscriptionResponse cancelProvisioning(@PathVariable UUID id, @Valid @RequestBody(required = false) CancelSubscriptionRequest request) {
        return subscriptionService.cancelProvisioning(id, request == null ? CancelSubscriptionRequest.EMPTY : request, ActorId.current());
    }

    @PostMapping("/{id}/entitlement/revoke")
    @RequiresPolicy(resource = "subscription", action = "write")
    @Operation(operationId = "revokeSubscriptionEntitlement", summary = "Registra la revocacion del entitlement por el fabricante",
            description = "Marca el entitlement REVOKED, deja la suscripcion SUSPENDED con motivo ENTITLEMENT_REVOKED y emite EntitlementRevoked.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Suscripcion suspendida"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ENTITLEMENT_MISSING | ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SubscriptionResponse revokeEntitlement(@PathVariable UUID id, @Valid @RequestBody(required = false) RevokeEntitlementRequest request) {
        return subscriptionService.revokeEntitlement(id, request == null ? null : request.reason(), ActorId.current());
    }

    @GetMapping("/{id}/renewals")
    @RequiresPolicy(resource = "subscription", action = "read")
    @Operation(operationId = "listSubscriptionRenewals", summary = "Lista las renovaciones de la suscripcion")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Renovaciones de la suscripcion"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<RenewalResponse> renewals(@PathVariable UUID id) {
        return renewalService.list(id);
    }

    @PostMapping("/{id}/renewals")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPolicy(resource = "renewal", action = "write")
    @Operation(operationId = "scheduleSubscriptionRenewal", summary = "Agenda la renovacion de la suscripcion",
            description = "Crea la renovacion SCHEDULED para la fecha indicada (o el fin de la vigencia) y emite RenewalDue una sola vez por suscripcion y fecha. 409 si auto_renew=false o la suscripcion no esta ACTIVE.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Renovacion agendada"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RenewalResponse scheduleRenewal(@PathVariable UUID id, @RequestBody(required = false) ScheduleRenewalRequest request) {
        return renewalService.schedule(id, request == null ? null : request.dueDate(), ActorId.current());
    }
}

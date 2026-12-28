package com.nexsys.marketplace.logistics.api;

import com.nexsys.marketplace.logistics.app.CreateRmaRequest;
import com.nexsys.marketplace.logistics.app.ReceiveRmaRequest;
import com.nexsys.marketplace.logistics.app.RmaResponse;
import com.nexsys.marketplace.logistics.app.RmaService;
import com.nexsys.marketplace.logistics.app.RmaSummaryResponse;
import com.nexsys.marketplace.logistics.domain.RmaStatus;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.api.Idempotent;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Superficie HTTP de RMA (WF-39): solicitud, aprobacion o rechazo, y recepcion con reposicion
 * ({@code RESTOCK}) o baja con nota credito ({@code SCRAP}). Crear y recibir son comandos
 * {@link Idempotent}: un reintento con la misma clave devuelve la respuesta original y no repone
 * stock ni acredita dos veces.
 */
@RestController
@RequestMapping("/api/v1/rmas")
@Tag(name = "Logistica", description = "Envios, seriales, POD y RMA (WF-38, WF-39)")
public class RmaController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";

    private final RmaService rmaService;

    public RmaController(RmaService rmaService) {
        this.rmaService = rmaService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Idempotent
    @RequiresPolicy(resource = "rma", action = "write")
    @Operation(operationId = "createRma", summary = "Solicita un RMA sobre una linea ya entregada (WF-39)",
            description = "La linea debe tener unidades entregadas: si no, 409 CONFLICT; la cantidad no puede exceder lo "
                    + "entregado y no devuelto. Con serial, el serial debe estar DELIVERED y ser del SKU de la linea. "
                    + "Escribe RmaRequested en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "RMA solicitado (o reproducido)",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = RmaResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED | IDEMPOTENCY_KEY_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: linea o serial inexistente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: linea sin entregas, cantidad sobre lo entregado o serial no entregado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RmaResponse create(@Valid @RequestBody CreateRmaRequest request) {
        return rmaService.create(request, ActorId.current());
    }

    @GetMapping
    @RequiresPolicy(resource = "rma", action = "read")
    @Operation(operationId = "listRmas", summary = "Lista RMAs del tenant o de una orden, opcionalmente por estado")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "RMAs encontrados"),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<RmaSummaryResponse> list(@RequestParam(required = false) UUID orderId,
                                         @RequestParam(required = false) RmaStatus status) {
        return rmaService.list(orderId, status);
    }

    @GetMapping("/{id}")
    @RequiresPolicy(resource = "rma", action = "read")
    @Operation(operationId = "getRma", summary = "Consulta un RMA por id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "RMA encontrado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = RmaResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el RMA no existe o no es del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RmaResponse get(@PathVariable UUID id) {
        return rmaService.get(id);
    }

    @PostMapping("/{id}/approve")
    @RequiresPolicy(resource = "rma", action = "write")
    @Operation(operationId = "approveRma", summary = "Aprueba un RMA (REQUESTED -> APPROVED)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "RMA aprobado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = RmaResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RmaResponse approve(@PathVariable UUID id) {
        return rmaService.approve(id, ActorId.current());
    }

    @PostMapping("/{id}/reject")
    @RequiresPolicy(resource = "rma", action = "write")
    @Operation(operationId = "rejectRma", summary = "Rechaza un RMA (REQUESTED -> REJECTED)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "RMA rechazado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = RmaResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RmaResponse reject(@PathVariable UUID id) {
        return rmaService.reject(id, ActorId.current());
    }

    @PostMapping("/{id}/receive")
    @Idempotent
    @RequiresPolicy(resource = "rma", action = "write")
    @Operation(operationId = "receiveRma", summary = "Recibe la mercancia del RMA (APPROVED -> CLOSED o CREDITED)",
            description = "RESTOCK repone stock con un movimiento RETURN y cierra el RMA (CLOSED); SCRAP emite nota credito "
                    + "por creditAmount sobre la factura activa de la orden (409 CONFLICT si no hay factura) y deja el RMA "
                    + "CREDITED. Si el RMA devolvio todo lo entregado, la orden y sus envios entregados pasan a RETURNED. "
                    + "Escribe RmaCompleted en el outbox. Un segundo receive responde 409.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "RMA recibido",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = RmaResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED | IDEMPOTENCY_KEY_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONFLICT: sin factura activa o sin nodo de reposicion",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "CREDIT_NOTE_EXCEEDS_BALANCE | IDEMPOTENCY_KEY_REUSED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public RmaResponse receive(@PathVariable UUID id, @Valid @RequestBody ReceiveRmaRequest request) {
        return rmaService.receive(id, request, ActorId.current());
    }
}

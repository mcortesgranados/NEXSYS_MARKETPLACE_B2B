package com.nexsys.marketplace.logistics.api;

import com.nexsys.marketplace.logistics.app.CancelShipmentRequest;
import com.nexsys.marketplace.logistics.app.CreateShipmentRequest;
import com.nexsys.marketplace.logistics.app.DeliverShipmentRequest;
import com.nexsys.marketplace.logistics.app.FailShipmentRequest;
import com.nexsys.marketplace.logistics.app.ShipmentResponse;
import com.nexsys.marketplace.logistics.app.ShipmentService;
import com.nexsys.marketplace.logistics.app.ShipmentSummaryResponse;
import com.nexsys.marketplace.logistics.app.TransitShipmentRequest;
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
 * Superficie HTTP de envios (WF-38, SM-06). Crear y entregar son comandos {@link Idempotent}
 * ({@code Idempotency-Key} obligatoria): un reintento del mismo cuerpo devuelve el envio original.
 * {@code pick}, {@code ship}, {@code in-transit}, {@code cancel}, {@code fail} y {@code retry} son
 * transiciones protegidas por la maquina de estados y el bloqueo optimista ({@code 409}).
 */
@RestController
@RequestMapping("/api/v1/shipments")
@Tag(name = "Logistica", description = "Envios, seriales, POD y RMA (WF-38, WF-39)")
public class ShipmentController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";

    private final ShipmentService shipmentService;

    public ShipmentController(ShipmentService shipmentService) {
        this.shipmentService = shipmentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Idempotent
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "createShipment", summary = "Crea un envio en CREATED con sus seriales (WF-38)",
            description = "La orden debe estar ALLOCATED o PARTIALLY_FULFILLED; cada linea declara los seriales despachados "
                    + "(uno por unidad) y la cantidad no excede lo pendiente de la linea. Un serial ya asignado a otro "
                    + "envio activo responde 409 CONFLICT (indice unico parcial de serial.active_shipment_id).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Envio creado (o reproducido)",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED | IDEMPOTENCY_KEY_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: orden, linea o serial inexistente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: serial en otro envio activo o cantidad sobre lo pendiente | ILLEGAL_STATE_TRANSITION: la orden no se puede enviar",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse create(@Valid @RequestBody CreateShipmentRequest request) {
        return shipmentService.create(request, ActorId.current());
    }

    @GetMapping
    @RequiresPolicy(resource = "shipment", action = "read")
    @Operation(operationId = "listShipments", summary = "Lista envios del tenant o de una orden")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envios encontrados"),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<ShipmentSummaryResponse> list(@RequestParam(required = false) UUID orderId) {
        return shipmentService.list(orderId);
    }

    @GetMapping("/{id}")
    @RequiresPolicy(resource = "shipment", action = "read")
    @Operation(operationId = "getShipment", summary = "Consulta un envio con su tracking y POD",
            description = "Devuelve lineas con serial, la linea de tiempo (tracking) y el POD si ya se entrego.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envio encontrado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el envio no existe o no es del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse get(@PathVariable UUID id) {
        return shipmentService.get(id);
    }

    @PostMapping("/{id}/pick")
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "pickShipment", summary = "Pasa el envio a PICKING y confirma las reservas",
            description = "CREATED -> PICKING. Confirma la reserva de cada linea (HELD -> CONFIRMED, reserved -> allocated); "
                    + "si la reserva no es confirmable responde 409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envio en preparacion",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONCURRENT_MODIFICATION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse pick(@PathVariable UUID id) {
        return shipmentService.pick(id, ActorId.current());
    }

    @PostMapping("/{id}/ship")
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "shipShipment", summary = "Despacha el envio (PICKING -> SHIPPED)",
            description = "Exige la reserva CONFIRMED y los seriales asignados (409 SERIAL_NOT_ASSIGNED si falta alguno); "
                    + "consume el stock asignado (on_hand y allocated bajan, movimiento OUT), deja los seriales IN_TRANSIT y "
                    + "escribe ShipmentDispatched en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envio despachado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "SERIAL_NOT_ASSIGNED | ILLEGAL_STATE_TRANSITION | CONFLICT | CONCURRENT_MODIFICATION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse ship(@PathVariable UUID id) {
        return shipmentService.ship(id, ActorId.current());
    }

    @PostMapping("/{id}/in-transit")
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "markShipmentInTransit", summary = "El transportista reporta el envio en ruta (SHIPPED -> IN_TRANSIT)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envio en transito",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse inTransit(@PathVariable UUID id,
                                      @Valid @RequestBody(required = false) TransitShipmentRequest request) {
        TransitShipmentRequest command = request == null ? TransitShipmentRequest.EMPTY : request;
        return shipmentService.markInTransit(id, command.description(), ActorId.current());
    }

    @PostMapping("/{id}/deliver")
    @Idempotent
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "deliverShipment", summary = "Entrega el envio con POD (IN_TRANSIT -> DELIVERED)",
            description = "Exige receivedBy y fecha de entrega (si no viene, ahora). Los seriales pasan a DELIVERED y se liberan "
                    + "del envio activo; escribe ShipmentDelivered en el outbox: Ordering actualiza la orden "
                    + "(PARTIALLY_FULFILLED o FULFILLED) y al quedar FULFILLED Billing emite la factura.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envio entregado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: falta el receptor | IDEMPOTENCY_KEY_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONCURRENT_MODIFICATION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse deliver(@PathVariable UUID id, @Valid @RequestBody DeliverShipmentRequest request) {
        return shipmentService.deliver(id, request, ActorId.current());
    }

    @PostMapping("/{id}/cancel")
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "cancelShipment", summary = "Cancela el envio antes de salir de bodega (CREATED o PICKING)",
            description = "Libera los seriales del envio activo para que puedan reasignarse.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envio cancelado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse cancel(@PathVariable UUID id,
                                   @Valid @RequestBody(required = false) CancelShipmentRequest request) {
        CancelShipmentRequest command = request == null ? CancelShipmentRequest.EMPTY : request;
        return shipmentService.cancel(id, command.reason(), ActorId.current());
    }

    @PostMapping("/{id}/fail")
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "failShipment", summary = "Registra una novedad de entrega (SHIPPED o IN_TRANSIT -> FAILED)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Novedad registrada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse fail(@PathVariable UUID id,
                                 @Valid @RequestBody(required = false) FailShipmentRequest request) {
        return shipmentService.fail(id, request == null ? null : request.reason(), ActorId.current());
    }

    @PostMapping("/{id}/retry")
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "retryShipment", summary = "Reintenta la entrega (FAILED -> IN_TRANSIT)",
            description = "El stock ya salio en el despacho: el reintento no vuelve a consumir inventario.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Envio en reintento",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = ShipmentResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ShipmentResponse retry(@PathVariable UUID id) {
        return shipmentService.retry(id, ActorId.current());
    }
}

package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.PriceCalculationRequest;
import com.nexsys.marketplace.pricing.app.PriceCalculationResponse;
import com.nexsys.marketplace.pricing.app.PriceCalculationService;
import com.nexsys.marketplace.pricing.app.PriceExplanationResponse;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Motor de precios (WF-15): calcula un precio explicable (201) y consulta o explica un calculo ya
 * emitido. No hay endpoints de edicion ni borrado: {@code PriceCalculation} es inmutable.
 */
@RestController
@RequestMapping("/api/v1/pricing")
@Tag(name = "Precios", description = "Calculo determinista de precio con desglose de 7 pasos (PriceCalculation inmutable)")
public class PricingController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasAnyRole('ADMIN', 'SALES_MANAGER', 'SALES', 'RESELLER')";

    private final PriceCalculationService priceCalculationService;

    public PricingController(PriceCalculationService priceCalculationService) {
        this.priceCalculationService = priceCalculationService;
    }

    @PostMapping("/calculations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "pricing", action = "write")
    @Operation(operationId = "calculatePrice", summary = "Calcula el precio de un SKU para un partner",
            description = "Resuelve la lista vigente (contrato vigente del partner y fabricante -> lista por tier -> lista "
                    + "publica) y el item que aplica por SKU, cantidad minima, termino y base (PER_UNIT, PER_SEAT, PER_TERM), "
                    + "aplica el motor de precio y persiste un PriceCalculation inmutable con desglose de 7 pasos, "
                    + "priceListVersion, validUntil (min(fin de vigencia de la lista, 24 h)) e inputsHash. Escribe "
                    + "PriceCalculated en el outbox. Replay con los mismos insumos y la misma fecha: mismo inputsHash y "
                    + "mismo finalPrice (se crea otro calculo).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Calculo creado e inmutable",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceCalculationResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: cuerpo invalido, cantidad o termino no positivos",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: partner o SKU inexistente en el tenant, o SKU no publicado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "PRICE_NOT_FOUND | SUBSCRIPTION_TERM_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceCalculationResponse calculate(@Valid @RequestBody PriceCalculationRequest request) {
        return priceCalculationService.calculate(request, ActorId.current());
    }

    @GetMapping("/calculations/{id}")
    @RequiresPolicy(resource = "pricing", action = "read")
    @Operation(operationId = "getPriceCalculation", summary = "Consulta un calculo de precio emitido",
            description = "Devuelve el PriceCalculation persistido con su desglose de 7 pasos, inputsHash y vigencia.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Calculo de precio",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceCalculationResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: calculo inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceCalculationResponse get(@PathVariable UUID id) {
        return priceCalculationService.get(id);
    }

    @GetMapping("/calculations/{id}/explain")
    @RequiresPolicy(resource = "pricing", action = "read")
    @Operation(operationId = "explainPriceCalculation", summary = "Explica un precio ya emitido paso a paso",
            description = "Devuelve el desglose persistido, priceListVersion, inputsHash y vigencia sin recalcular; la IA y "
                    + "el portal solo explican un PriceCalculation existente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Explicacion del precio",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceExplanationResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: calculo inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceExplanationResponse explain(@PathVariable UUID id) {
        return priceCalculationService.explain(id);
    }
}

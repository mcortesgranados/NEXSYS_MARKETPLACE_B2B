package com.nexsys.marketplace.logistics.api;

import com.nexsys.marketplace.logistics.app.RegisterSerialRequest;
import com.nexsys.marketplace.logistics.app.SerialResponse;
import com.nexsys.marketplace.logistics.app.SerialService;
import com.nexsys.marketplace.logistics.domain.SerialStatus;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Superficie HTTP de seriales (WF-38): alta en bodega y consulta por SKU y estado. */
@RestController
@RequestMapping("/api/v1/serials")
@Tag(name = "Logistica", description = "Envios, seriales, POD y RMA (WF-38, WF-39)")
public class SerialController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";

    private final SerialService serialService;

    public SerialController(SerialService serialService) {
        this.serialService = serialService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPolicy(resource = "shipment", action = "write")
    @Operation(operationId = "registerSerial", summary = "Registra un serial en bodega (IN_STOCK)",
            description = "El numero de serial es unico por tenant (409 CONFLICT si se repite).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Serial registrado",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = SerialResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: numero de serial repetido",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SerialResponse register(@Valid @RequestBody RegisterSerialRequest request) {
        return serialService.register(request, ActorId.current());
    }

    @GetMapping
    @RequiresPolicy(resource = "shipment", action = "read")
    @Operation(operationId = "listSerials", summary = "Lista seriales del tenant, opcionalmente por SKU y estado")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Seriales encontrados"),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<SerialResponse> list(@RequestParam(required = false) UUID skuId,
                                     @RequestParam(required = false) SerialStatus status) {
        return serialService.list(skuId, status);
    }
}

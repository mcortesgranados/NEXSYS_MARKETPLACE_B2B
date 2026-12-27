package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.ConversionResponse;
import com.nexsys.marketplace.pricing.app.ConvertAmountRequest;
import com.nexsys.marketplace.pricing.app.CurrencyConfigResponse;
import com.nexsys.marketplace.pricing.app.FxRateService;
import com.nexsys.marketplace.pricing.app.TaxRequest;
import com.nexsys.marketplace.pricing.app.TaxResponse;
import com.nexsys.marketplace.pricing.app.TaxService;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Moneda, tasa de cambio e impuesto (WF-18): conversiones y calculo de impuesto de una linea con las
 * tasas registradas en {@code fx_rate} y {@code tax_rate}. Todos los endpoints exigen {@code pricing:read}.
 */
@RestController
@RequestMapping("/api/v1/pricing")
@Tag(name = "Precios", description = "Calculo determinista de precio, moneda e impuestos")
public class MoneyController {

    private static final String PROBLEM = "application/problem+json";

    private final FxRateService fxRateService;
    private final TaxService taxService;

    public MoneyController(FxRateService fxRateService, TaxService taxService) {
        this.fxRateService = fxRateService;
        this.taxService = taxService;
    }

    @PostMapping("/convert")
    @RequiresPolicy(resource = "pricing", action = "read")
    @Operation(operationId = "convertCurrency", summary = "Convierte un importe entre dos monedas",
            description = "Usa la tasa registrada mas reciente en fx_rate con fecha igual o anterior a onDate (hoy por "
                    + "defecto) y redondea HALF_UP a la unidad menor de la moneda destino. Sin tasa: 422 FX_RATE_UNAVAILABLE.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Conversion",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ConversionResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "FX_RATE_UNAVAILABLE",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ConversionResponse convert(@Valid @RequestBody ConvertAmountRequest request) {
        return fxRateService.convert(request);
    }

    @PostMapping("/tax")
    @RequiresPolicy(resource = "pricing", action = "read")
    @Operation(operationId = "calculateTax", summary = "Calcula el impuesto de una linea",
            description = "EXEMPT es 0 % sin consultar tasa; el resto exige tasa vigente por pais y tax_category (si no, "
                    + "422 TAX_RATE_UNAVAILABLE). Impuesto y total se redondean HALF_UP a la unidad menor de la moneda.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Impuesto de la linea",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TaxResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "TAX_RATE_UNAVAILABLE",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public TaxResponse tax(@Valid @RequestBody TaxRequest request) {
        return taxService.tax(request);
    }

    @GetMapping("/currencies/{currency}")
    @RequiresPolicy(resource = "pricing", action = "read")
    @Operation(operationId = "getCurrencyMinorUnits", summary = "Unidades menores vigentes de una moneda",
            description = "Lee currency_config en la fecha dada (hoy por defecto) y cae a las unidades ISO 4217 si la moneda "
                    + "no tiene fila vigente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Configuracion de la moneda",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CurrencyConfigResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CurrencyConfigResponse minorUnits(@PathVariable String currency,
                                             @RequestParam(required = false)
                                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate onDate) {
        return fxRateService.minorUnits(currency, onDate);
    }
}

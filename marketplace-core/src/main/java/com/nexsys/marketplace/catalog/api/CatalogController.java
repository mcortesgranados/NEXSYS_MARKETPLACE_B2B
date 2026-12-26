package com.nexsys.marketplace.catalog.api;

import com.nexsys.marketplace.catalog.app.CatalogResponse;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CategoryResponse;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.DefineAttributeRequest;
import com.nexsys.marketplace.catalog.app.MoveCategoryRequest;
import com.nexsys.marketplace.catalog.app.ProductAttributeResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Catalogo, categorias y atributos (WF-09). Escrituras: {@code ADMIN} o {@code SALES_MANAGER} y
 * {@code catalog:write}; lecturas: {@code catalog:read}.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Catalogo", description = "Catalogos, categorias con path materializado y atributos")
public class CatalogController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasRole('ADMIN') or hasRole('SALES_MANAGER')";

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @PostMapping("/catalogs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "createCatalog", summary = "Crea un catalogo",
            description = "Alta de un catalogo del tenant con nombre unico, moneda por defecto (ISO 4217) y locale opcional (es-CO por defecto). Escribe CatalogCreated en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Catalogo creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CatalogResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: nombre de catalogo duplicado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CatalogResponse createCatalog(@Valid @RequestBody CreateCatalogRequest request) {
        return catalogService.createCatalog(request, ActorId.current());
    }

    @GetMapping("/catalogs")
    @RequiresPolicy(resource = "catalog", action = "read")
    @Operation(operationId = "listCatalogs", summary = "Lista los catalogos del tenant",
            description = "Catalogos del tenant en contexto ordenados por nombre.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Catalogos",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CatalogResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<CatalogResponse> listCatalogs() {
        return catalogService.listCatalogs();
    }

    @PostMapping("/catalogs/{id}/categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "createCategory", summary = "Crea una categoria en el catalogo",
            description = "Crea una categoria (raiz si parentId es nulo). El path es el del padre mas el segmento normalizado del nombre; si el padre esta INACTIVE responde 409. Escribe CategoryCreated en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Categoria creada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CategoryResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: catalogo o categoria padre inexistente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: path duplicado | ILLEGAL_STATE_TRANSITION: padre INACTIVE",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CategoryResponse createCategory(@PathVariable UUID id, @Valid @RequestBody CreateCategoryRequest request) {
        return catalogService.createCategory(id, request, ActorId.current());
    }

    @GetMapping("/catalogs/{id}/categories")
    @RequiresPolicy(resource = "catalog", action = "read")
    @Operation(operationId = "listCategories", summary = "Lista las categorias del catalogo",
            description = "Categorias del catalogo ordenadas por path materializado (el subarbol queda contiguo).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Categorias",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CategoryResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: catalogo inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<CategoryResponse> listCategories(@PathVariable UUID id) {
        return catalogService.listCategories(id);
    }

    @PostMapping("/categories/{id}/move")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "moveCategory", summary = "Mueve la categoria bajo otro padre",
            description = "Reubica la categoria (parentId nulo = raiz) y recalcula el path del subarbol. Mover a si misma o a un descendiente es 422 CATEGORY_CYCLE; path de destino existente es 409 CONFLICT.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Categoria movida",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CategoryResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: categoria o destino inexistente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: path duplicado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "CATEGORY_CYCLE: destino igual o descendiente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CategoryResponse moveCategory(@PathVariable UUID id, @Valid @RequestBody MoveCategoryRequest request) {
        return catalogService.moveCategory(id, request, ActorId.current());
    }

    @PostMapping("/categories/{id}/deactivate")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "deactivateCategory", summary = "Desactiva la categoria",
            description = "Pasa la categoria a INACTIVE; con productos PUBLISHED colgando de ella responde 409 ILLEGAL_STATE_TRANSITION. Deja audit_event CategoryDeactivated.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Categoria INACTIVE",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CategoryResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CategoryResponse deactivateCategory(@PathVariable UUID id) {
        return catalogService.deactivateCategory(id, ActorId.current());
    }

    @PostMapping("/categories/{id}/activate")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "activateCategory", summary = "Reactiva la categoria",
            description = "Pasa la categoria INACTIVE a ACTIVE; 409 ILLEGAL_STATE_TRANSITION si ya esta ACTIVE.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Categoria ACTIVE",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CategoryResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CategoryResponse activateCategory(@PathVariable UUID id) {
        return catalogService.activateCategory(id, ActorId.current());
    }

    @PostMapping("/attributes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "defineAttribute", summary = "Define un atributo de catalogo",
            description = "Define un atributo en el catalogo (code unico por catalogo, name, type TEXT/NUMBER/BOOLEAN/ENUM, unit opcional, filterable). Deja audit_event ProductAttributeDefined.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Atributo definido",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductAttributeResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: catalogo inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: code duplicado en el catalogo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ProductAttributeResponse defineAttribute(@Valid @RequestBody DefineAttributeRequest request) {
        return catalogService.defineAttribute(request, ActorId.current());
    }

    @GetMapping("/attributes")
    @RequiresPolicy(resource = "catalog", action = "read")
    @Operation(operationId = "listAttributes", summary = "Lista los atributos del tenant o de un catalogo",
            description = "Atributos definidos ordenados por codigo; filtro opcional catalogId.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Atributos",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductAttributeResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: catalogo inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<ProductAttributeResponse> listAttributes(@RequestParam(required = false) UUID catalogId) {
        return catalogService.listAttributes(catalogId);
    }
}

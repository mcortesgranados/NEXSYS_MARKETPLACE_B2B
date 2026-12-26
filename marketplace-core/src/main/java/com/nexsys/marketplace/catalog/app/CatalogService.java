package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.Catalog;
import com.nexsys.marketplace.catalog.domain.CatalogRepository;
import com.nexsys.marketplace.catalog.domain.Category;
import com.nexsys.marketplace.catalog.domain.CategoryRepository;
import com.nexsys.marketplace.catalog.domain.ProductAttribute;
import com.nexsys.marketplace.catalog.domain.ProductAttributeRepository;
import com.nexsys.marketplace.catalog.domain.ProductRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Catalogo, categorias y atributos (WF-09): alta y listado de catalogos, arbol de categorias con
 * {@code path} materializado (mover recalcula el subarbol y un ciclo es {@code 422 CATEGORY_CYCLE}),
 * baja y alta de categorias (una categoria con productos publicados no se desactiva: {@code 409}) y
 * definiciones de atributo por catalogo.
 *
 * <p>Outbox: {@code CatalogCreated} y {@code CategoryCreated}. El resto de comandos deja
 * {@code audit_event} via {@link Audited}. Todo se filtra por el tenant del contexto.</p>
 */
@Service
public class CatalogService {

    private static final String CATALOG_AGGREGATE = "Catalog";
    private static final String CATEGORY_AGGREGATE = "Category";
    private static final int EVENT_VERSION = 1;

    private final CatalogRepository catalogs;
    private final CategoryRepository categories;
    private final ProductAttributeRepository attributes;
    private final ProductRepository products;
    private final OutboxWriter outboxWriter;

    public CatalogService(CatalogRepository catalogs, CategoryRepository categories,
                          ProductAttributeRepository attributes, ProductRepository products,
                          OutboxWriter outboxWriter) {
        this.catalogs = catalogs;
        this.categories = categories;
        this.attributes = attributes;
        this.products = products;
        this.outboxWriter = outboxWriter;
    }

    @Transactional
    @Audited(action = "CatalogCreated", resourceType = "Catalog")
    public CatalogResponse createCatalog(CreateCatalogRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Catalog catalog = Catalog.create(tenantId, request.name(), request.defaultCurrency(), request.defaultLocale());
        if (catalogs.existsByName(tenantId, catalog.getName())) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un catalogo con el nombre " + catalog.getName());
        }
        Catalog saved = catalogs.save(catalog);
        outboxWriter.append(tenantId, CATALOG_AGGREGATE, saved.getId(), "CatalogCreated", EVENT_VERSION,
                catalogPayload(saved));
        return CatalogResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<CatalogResponse> listCatalogs() {
        UUID tenantId = TenantContextHolder.require();
        return catalogs.findAll(tenantId).stream().map(CatalogResponse::from).toList();
    }

    @Transactional
    @Audited(action = "CategoryCreated", resourceType = "Category")
    public CategoryResponse createCategory(UUID catalogId, CreateCategoryRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requireCatalog(tenantId, catalogId);
        Category parent = null;
        if (request.parentId() != null) {
            parent = categories.findById(tenantId, request.parentId())
                    .filter(found -> found.getCatalogId().equals(catalogId))
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Categoria padre no encontrada"));
        }
        Category category = Category.create(tenantId, catalogId, parent, request.name());
        if (categories.existsByPath(tenantId, catalogId, category.getPath())) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe una categoria con el path " + category.getPath());
        }
        Category saved = categories.save(category);
        outboxWriter.append(tenantId, CATEGORY_AGGREGATE, saved.getId(), "CategoryCreated", EVENT_VERSION,
                categoryPayload(saved));
        return CategoryResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories(UUID catalogId) {
        UUID tenantId = TenantContextHolder.require();
        requireCatalog(tenantId, catalogId);
        return categories.findByCatalog(tenantId, catalogId).stream().map(CategoryResponse::from).toList();
    }

    /**
     * Mueve la categoria bajo otro padre (o a la raiz) y recalcula el {@code path} del subarbol. Mover a un
     * descendiente es {@code 422 CATEGORY_CYCLE}; si el nuevo path ya existe, {@code 409 CONFLICT}.
     */
    @Transactional
    @Audited(action = "CategoryMoved", resourceType = "Category")
    public CategoryResponse moveCategory(UUID categoryId, MoveCategoryRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Category category = requireCategory(tenantId, categoryId);
        Category parent = null;
        if (request.parentId() != null) {
            parent = categories.findById(tenantId, request.parentId())
                    .filter(found -> found.getCatalogId().equals(category.getCatalogId()))
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Categoria destino no encontrada"));
        }
        String newPath = parent == null
                ? Category.slug(category.getName())
                : parent.getPath() + "/" + Category.slug(category.getName());
        if (!newPath.equals(category.getPath()) && categories.existsByPath(tenantId, category.getCatalogId(), newPath)) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe una categoria con el path " + newPath);
        }
        String previousPath = category.moveTo(parent);
        Category saved = categories.save(category);
        if (previousPath != null) {
            categories.repathSubtree(tenantId, saved.getCatalogId(), previousPath, saved.getPath());
        }
        return CategoryResponse.from(saved);
    }

    /** Desactiva la categoria; con productos {@code PUBLISHED} colgando de ella es {@code 409}. */
    @Transactional
    @Audited(action = "CategoryDeactivated", resourceType = "Category")
    public CategoryResponse deactivateCategory(UUID categoryId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Category category = requireCategory(tenantId, categoryId);
        long published = products.countPublishedByCategory(tenantId, categoryId);
        if (published > 0) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La categoria tiene " + published + " producto(s) publicado(s) y no se puede desactivar");
        }
        category.deactivate();
        return CategoryResponse.from(categories.save(category));
    }

    @Transactional
    @Audited(action = "CategoryActivated", resourceType = "Category")
    public CategoryResponse activateCategory(UUID categoryId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Category category = requireCategory(tenantId, categoryId);
        category.activate();
        return CategoryResponse.from(categories.save(category));
    }

    @Transactional
    @Audited(action = "ProductAttributeDefined", resourceType = "ProductAttribute")
    public ProductAttributeResponse defineAttribute(DefineAttributeRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requireCatalog(tenantId, request.catalogId());
        ProductAttribute attribute = ProductAttribute.define(tenantId, request.catalogId(), request.code(),
                request.name(), request.type(), request.unit(), request.filterable());
        if (attributes.existsByCode(tenantId, request.catalogId(), attribute.getCode())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Ya existe un atributo con el codigo " + attribute.getCode() + " en el catalogo");
        }
        return ProductAttributeResponse.from(attributes.save(attribute));
    }

    @Transactional(readOnly = true)
    public List<ProductAttributeResponse> listAttributes(UUID catalogId) {
        UUID tenantId = TenantContextHolder.require();
        List<ProductAttribute> found = catalogId == null
                ? attributes.findAll(tenantId)
                : attributes.findByCatalog(tenantId, requireCatalog(tenantId, catalogId).getId());
        return found.stream().map(ProductAttributeResponse::from).toList();
    }

    private Catalog requireCatalog(UUID tenantId, UUID catalogId) {
        return catalogs.findById(tenantId, catalogId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Catalogo no encontrado"));
    }

    private Category requireCategory(UUID tenantId, UUID categoryId) {
        return categories.findById(tenantId, categoryId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Categoria no encontrada"));
    }

    private static Map<String, Object> catalogPayload(Catalog catalog) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("catalogId", catalog.getId().toString());
        payload.put("name", catalog.getName());
        payload.put("status", catalog.getStatus().name());
        payload.put("defaultCurrency", catalog.getDefaultCurrency());
        payload.put("defaultLocale", catalog.getDefaultLocale());
        return payload;
    }

    private static Map<String, Object> categoryPayload(Category category) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("categoryId", category.getId().toString());
        payload.put("catalogId", category.getCatalogId().toString());
        payload.put("parentId", category.getParentId() == null ? null : category.getParentId().toString());
        payload.put("name", category.getName());
        payload.put("path", category.getPath());
        payload.put("status", category.getStatus().name());
        return payload;
    }
}

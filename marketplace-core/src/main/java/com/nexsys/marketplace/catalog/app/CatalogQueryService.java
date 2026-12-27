package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.AttributeType;
import com.nexsys.marketplace.catalog.domain.AttributeValueNormalizer;
import com.nexsys.marketplace.catalog.domain.CatalogSearchHit;
import com.nexsys.marketplace.catalog.domain.CatalogSearchPort;
import com.nexsys.marketplace.catalog.domain.CatalogSearchQuery;
import com.nexsys.marketplace.catalog.domain.CatalogSearchResult;
import com.nexsys.marketplace.catalog.domain.Category;
import com.nexsys.marketplace.catalog.domain.CategoryRepository;
import com.nexsys.marketplace.catalog.domain.PartnerEligibilityPort;
import com.nexsys.marketplace.catalog.domain.PartnerEligibilitySpec;
import com.nexsys.marketplace.catalog.domain.PartnerSnapshot;
import com.nexsys.marketplace.catalog.domain.SearchText;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Busqueda del catalogo para un partner (WF-11, 02 §4.4). El resultado se limita a los SKU publicados y
 * activos de los fabricantes <b>elegibles</b> para el partner: autorizacion vigente (regla de
 * {@code AuthorizationPolicy}, WF-05) y contrato activo vigente (regla de {@code ContractEvaluator}, WF-08)
 * en la fecha del reloj inyectado; la especificacion es {@link PartnerEligibilitySpec}. Un partner sin
 * autorizacion o sin contrato recibe un conjunto vacio, no un {@code 403}; un partner que no existe en el
 * tenant es {@code 404 NOT_FOUND}.
 *
 * <p>Parametros: {@code q} texto libre (se normaliza y cada palabra debe aparecer en el texto de busqueda
 * del producto), {@code attrs} pares {@code codigo=valor} separados por coma con semantica AND (el valor
 * se normaliza con {@link AttributeValueNormalizer}: numerico canonico o texto sin acentos), {@code categoryId}
 * (incluye el subarbol por el path materializado), {@code manufacturerId}, {@code page} (0 por defecto) y
 * {@code size} (20 por defecto, maximo 100).</p>
 */
@Service
public class CatalogQueryService {

    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 100;
    private static final Pattern NUMBER_LITERAL = Pattern.compile("^[+-]?\\d+(\\.\\d+)?$");

    private final PartnerEligibilityPort partnerEligibility;
    private final CatalogSearchPort catalogSearch;
    private final CategoryRepository categories;
    private final Clock clock;

    public CatalogQueryService(PartnerEligibilityPort partnerEligibility, CatalogSearchPort catalogSearch,
                               CategoryRepository categories, Clock clock) {
        this.partnerEligibility = partnerEligibility;
        this.catalogSearch = catalogSearch;
        this.categories = categories;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CatalogSearchResponse search(String q, String attrs, UUID categoryId, UUID manufacturerId,
                                        UUID partnerId, Integer page, Integer size) {
        return search(q, attrs, categoryId, manufacturerId, partnerId, page, size, null);
    }

    /** Igual que el anterior con filtro opcional por {@code skuId} (ficha de SKU del portal, FE-02). */
    @Transactional(readOnly = true)
    public CatalogSearchResponse search(String q, String attrs, UUID categoryId, UUID manufacturerId,
                                        UUID partnerId, Integer page, Integer size, UUID skuId) {
        UUID tenantId = TenantContextHolder.require();
        if (partnerId == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "partnerId es obligatorio para la busqueda de catalogo");
        }
        int effectivePage = page == null ? 0 : page;
        int effectiveSize = size == null ? DEFAULT_SIZE : size;
        if (effectivePage < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "page no puede ser negativo");
        }
        if (effectiveSize < 1 || effectiveSize > MAX_SIZE) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "size debe estar entre 1 y " + MAX_SIZE + " (recibido " + effectiveSize + ")");
        }
        PartnerSnapshot partner = partnerEligibility.findPartner(tenantId, partnerId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado"));
        LocalDate today = LocalDate.now(clock);
        Set<UUID> eligible = partner.isActive()
                ? PartnerEligibilitySpec.eligibleManufacturers(partner,
                        partnerEligibility.findAuthorizations(tenantId, partnerId),
                        partnerEligibility.findContracts(tenantId, partnerId), today)
                : Set.of();
        String categoryPath = null;
        if (categoryId != null) {
            Category category = categories.findById(tenantId, categoryId)
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Categoria no encontrada"));
            categoryPath = category.getPath();
        }
        CatalogSearchQuery query = new CatalogSearchQuery(tenantId, SearchText.tokens(q), parseAttributes(attrs),
                categoryPath, manufacturerId, skuId, effectivePage, effectiveSize);
        CatalogSearchResult result = catalogSearch.search(query, eligible);
        long eligibleCount = catalogSearch.countEligible(tenantId, eligible);
        List<CatalogSearchItemResponse> items = result.hits().stream().map(CatalogSearchItemResponse::from).toList();
        return CatalogSearchResponse.of(items, effectivePage, effectiveSize, result.totalElements(),
                eligibleCount, result.facets());
    }

    /**
     * Parsea {@code attrs} ({@code "ram_gb=16,storage_gb=512"}) a codigo normalizado -> valor normalizado.
     * Un par sin {@code =}, vacio, repetido o con valor no normalizable es {@code 400 VALIDATION_FAILED}.
     */
    static Map<String, String> parseAttributes(String attrs) {
        if (attrs == null || attrs.isBlank()) {
            return Map.of();
        }
        Map<String, String> parsed = new LinkedHashMap<>();
        for (String rawPair : attrs.split(",")) {
            String pair = rawPair.trim();
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            if (equals <= 0 || equals == pair.length() - 1) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "attrs debe ser una lista codigo=valor separada por comas (recibido '" + pair + "')");
            }
            String code = pair.substring(0, equals).trim().toLowerCase(Locale.ROOT);
            String value = pair.substring(equals + 1).trim();
            if (parsed.containsKey(code)) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "Atributo repetido en attrs: " + code);
            }
            parsed.put(code, normalizeFilterValue(value));
        }
        return parsed;
    }

    /** Un valor numerico se normaliza como NUMBER ({@code 16.0 -> 16}); el resto como texto. */
    private static String normalizeFilterValue(String value) {
        AttributeType type = NUMBER_LITERAL.matcher(value).matches() ? AttributeType.NUMBER : AttributeType.TEXT;
        return AttributeValueNormalizer.normalize(type, value);
    }
}

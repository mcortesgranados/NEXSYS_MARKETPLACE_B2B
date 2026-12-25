"""Definicion de los diagramas UML del Marketplace B2B (SVG generado en build).

Cada funcion `@builder` devuelve un Diagram o SequenceDiagram; `build_all()`
produce el HTML de cada figura y la lista de avisos de geometria.
"""
from html import escape

from uml_kit import Diagram, SequenceDiagram, text_width


BUILDERS = {}


def builder(key, caption, group, title):
    def wrap(fn):
        BUILDERS[key] = {"fn": fn, "caption": caption, "group": group, "title": title}
        return fn

    return wrap


def _figure(svg, caption):
    return (
        '<figure class="uml-figure">\n'
        f"{svg}\n"
        f'<figcaption class="chain-caption">{escape(caption)}</figcaption>\n'
        "</figure>"
    )


def build_all():
    result = {}
    for key, meta in BUILDERS.items():
        figure = meta["fn"]()
        if isinstance(figure, SequenceDiagram):
            svg, issues = figure.render(), list(figure.issues)
        else:
            svg, issues = figure.render(), figure.audit()
        result[key] = {
            "html": _figure(svg, meta["caption"]),
            "issues": issues,
            "title": meta["title"],
            "group": meta["group"],
        }
    return result


# ---------------------------------------------------------------------------
# UC-01 · Casos de uso
# ---------------------------------------------------------------------------
def _actor(d, cx, cy, name, sub=None):
    color = "var(--ink)"
    parts = d.parts
    parts.append(
        f'<circle cx="{cx}" cy="{cy - 30}" r="8.5" fill="var(--surface)" stroke="{color}" stroke-width="1.7"/>'
    )
    parts.append(
        f'<path d="M {cx} {cy - 21.5} V {cy} M {cx - 15} {cy - 12} H {cx + 15} '
        f'M {cx} {cy} L {cx - 12} {cy + 21} M {cx} {cy} L {cx + 12} {cy + 21}" '
        f'fill="none" stroke="{color}" stroke-width="1.7" stroke-linecap="round"/>'
    )
    d.text(cx, cy + 40, name, size=10.4, weight="700", anchor="middle")
    if sub:
        d.text(cx, cy + 53, sub, size=8.8, anchor="middle", fill="var(--muted)")


@builder(
    "uc-01",
    "El reseller es el actor que cotiza, ordena y consume el copiloto; el ejecutivo comercial aprueba excepciones y gobierna catálogo, precios y contratos; finanzas responde por crédito y facturación; operaciones y fabricante responden por aprovisionamiento y entrega.",
    "Casos de uso",
    "Actores y casos de uso",
)
def uc_01():
    d = Diagram(
        980,
        552,
        "UC-01 · Actores y casos de uso — qué hace cada rol dentro del marketplace",
        "Diagrama de casos de uso: reseller, ejecutivo comercial, finanzas, operaciones y fabricante frente a los servicios del marketplace",
    )
    d.parts.append(
        '<rect x="246" y="42" width="488" height="490" rx="14" fill="none" '
        'stroke="var(--line-strong)" stroke-width="1.3" stroke-dasharray="7 5"/>'
    )
    d.text(490, 66, "Marketplace B2B Nexsys", size=12.2, weight="700", anchor="middle", fill="var(--accent)")

    cases = [
        "Cotizar con precio explicable y vigente",
        "Aprobar descuento fuera de política",
        "Ordenar con crédito y reserva de ATP",
        "Aprovisionar suscripción cloud",
        "Facturar, conciliar y emitir nota crédito",
        "Despachar, entregar y gestionar RMA",
        "Consultar y preparar cotización con el copiloto",
        "Gobernar catálogo, precios y contratos",
    ]
    centers = [100 + i * 55 for i in range(len(cases))]

    left = {"reseller": (112, 168), "comercial": (112, 438)}
    right = {"finanzas": (868, 150), "operaciones": (868, 438)}
    _actor(d, *left["reseller"], "Reseller", "comprador autorizado")
    _actor(d, *left["comercial"], "Ejecutivo comercial", "Nexsys · pricing y contratos")
    _actor(d, *right["finanzas"], "Finanzas y crédito", "Nexsys / ERP")
    _actor(d, *right["operaciones"], "Operaciones y fabricante", "logística y aprovisionamiento")

    links = [
        ("reseller", 0), ("reseller", 2), ("reseller", 3), ("reseller", 6),
        ("comercial", 1), ("comercial", 7),
        ("finanzas", 2), ("finanzas", 4),
        ("operaciones", 3), ("operaciones", 5),
    ]

    for idx, (label, cy) in enumerate(zip(cases, centers)):
        d.parts.append(
            f'<ellipse cx="490" cy="{cy}" rx="152" ry="20" fill="var(--surface)" '
            f'stroke="var(--line-strong)" stroke-width="1.2"/>'
        )
        d.text(490, cy + 4, label, size=10.1, anchor="middle")

    for who, idx in links:
        cy_case = centers[idx]
        if who in left:
            cx, cy = left[who]
            x1, y1 = cx + 22, cy - 8
            x2, y2 = 338, cy_case
        else:
            cx, cy = right[who]
            x1, y1 = cx - 22, cy - 8
            x2, y2 = 642, cy_case
        d.parts.append(
            f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="var(--muted)" '
            f'stroke-width="1.15" opacity="0.85"/>'
        )
    return d


# ---------------------------------------------------------------------------
# PKG-01 · Estructura interna de un modulo
# ---------------------------------------------------------------------------
def _pkg(d, x, y, w, h, name, sub=None, core=False):
    fill = "var(--accent-soft)" if core else "var(--surface-2)"
    stroke = "var(--accent)" if core else "var(--line-strong)"
    d.parts.append(
        f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="10" fill="{fill}" '
        f'stroke="{stroke}" stroke-width="1.3"/>'
    )
    if sub:
        d.text(x + w / 2, y + h / 2 - 2, name, size=11.4, weight="700", anchor="middle")
        d.text(x + w / 2, y + h / 2 + 12, sub, size=8.6, anchor="middle", fill="var(--muted)")
    else:
        d.text(x + w / 2, y + h / 2 + 4, name, size=11.4, weight="700", anchor="middle")


@builder(
    "pkg-01",
    "Cada módulo del monolito se corta en cuatro capas. La dependencia siempre apunta hacia el dominio: api no tiene reglas, app orquesta y transacciona, domain decide sin conocer el framework e infra implementa los puertos. ArchUnit verificará que las flechas no se inviertan.",
    "Paquetes",
    "Estructura interna de un módulo (ejemplo pricing)",
)
def pkg_01():
    d = Diagram(
        980,
        444,
        "PKG-01 · Estructura interna de un módulo — ejemplo pricing",
        "Diagrama de paquetes: api, app, domain e infra dentro de un modulo del monolito, con dependencias hacia el dominio",
    )
    _pkg(d, 40, 52, 340, 62, "api · PricingController", "REST /api/v1 · DTOs · validación · ProblemDetail", core=False)
    _pkg(d, 40, 166, 340, 76, "app · PricingAppService", "@Transactional · orquesta caso de uso · publica eventos", core=False)
    d.parts.append(
        '<rect x="500" y="150" width="300" height="166" rx="10" fill="var(--accent-soft)" '
        'stroke="var(--accent)" stroke-width="1.3"/>'
    )
    d.text(512, 174, "domain", size=11.4, weight="700")
    for i, line in enumerate([
        "PriceList (raíz) · PriceRule · PriceCalculation",
        "Money · reglas de negocio · eventos",
        "puertos de repositorio (interfaces)",
        "invariantes: precio ≥ 0, vigencia, prioridad",
        "sin Spring MVC, sin Jackson, sin HTTP",
    ]):
        d.text(512, 198 + i * 17, line, size=8.8, fill="var(--muted)")
    _pkg(d, 500, 352, 300, 60, "infra", "JpaPriceListRepository · OutboxWriter · mapeos")

    d.arrow([(210, 114), (210, 166)], label="comando / consulta", at=(218, 144), label_anchor="start")
    d.arrow([(380, 204), (500, 204)], label="invoca el agregado", at=(440, 186))
    d.arrow([(650, 352), (650, 316)], label="implementa puertos", at=(660, 338), label_anchor="start")

    d.note(812, 150, 148, ["Regla de arquitectura", "domain no importa", "Spring MVC, Jackson", "ni HTTP. JPA s\u00ed se", "permite en el agregado."])
    d.note(40, 282, 340, ["api no contiene reglas · app no calcula precio", "el precio lo decide el dominio con Money", "las pruebas de arquitectura corren en CI"])
    return d


# ---------------------------------------------------------------------------
# PKG-02 · Dependencias entre modulos
# ---------------------------------------------------------------------------
@builder(
    "pkg-02",
    "Los trece paquetes del monolito en cuatro niveles. Las flechas bajan en un solo sentido; una dependencia inversa o un import directo entre contextos no permitidos rompe la prueba de arquitectura antes de llegar a main.",
    "Paquetes",
    "Dependencias permitidas entre módulos",
)
def pkg_02():
    d = Diagram(
        980,
        510,
        "PKG-02 · Dependencias permitidas entre módulos del monolito",
        "Diagrama de paquetes por capas: api, contextos de orquestacion e integracion, contextos de soporte comercial y base compartida",
    )

    def band(y, h, lines):
        d.parts.append(
            f'<rect x="20" y="{y}" width="940" height="{h}" rx="14" fill="none" '
            f'stroke="var(--line-strong)" stroke-width="1.2" stroke-dasharray="6 5"/>'
        )
        for i, line in enumerate(lines):
            d.text(34, y + h / 2 + (i - (len(lines) - 1) / 2) * 14 + 4, line, size=10.0,
                   weight="700", fill="var(--muted)")

    band(44, 62, ["Entrada"])
    _pkg(d, 340, 54, 300, 42, "api", "REST /api/v1 · DTOs · ProblemDetail · OpenAPI")

    band(148, 94, ["Orquestación", "e integración"])
    top = [
        ("sales", "carrito · cotización"),
        ("ordering", "orden · fulfillment"),
        ("billing", "factura · nota crédito"),
        ("subscriptions", "término · renovación"),
        ("logistics", "despacho · RMA"),
        ("integration", "ERP · CRM · fabricantes"),
    ]
    for i, (name, sub) in enumerate(top):
        _pkg(d, 140 + i * 137, 166, 129, 58, name, sub)

    band(284, 84, ["Soporte", "comercial"])
    mid = [
        ("network", "partners · contratos"),
        ("catalog", "producto · SKU"),
        ("pricing", "precio · descuentos"),
        ("inventory", "stock · ATP · reservas"),
    ]
    for i, (name, sub) in enumerate(mid):
        _pkg(d, 140 + i * 206, 300, 196, 52, name, sub)

    band(410, 80, ["Base"])
    _pkg(d, 140, 426, 396, 50, "shared", "Money · IDs · DomainException · eventos")
    _pkg(d, 558, 426, 396, 50, "platform", "tenant · identidad · acceso · auditoría")

    d.arrow([(126, 106), (126, 148)], label="autoriza, valida y delega", at=(136, 131), label_anchor="start")
    d.arrow([(126, 242), (126, 284)], label="consulta contrato, precio, stock y producto", at=(136, 267), label_anchor="start")
    d.arrow([(126, 368), (126, 410)], label="usa kernel y plataforma sin lógica de negocio", at=(136, 393), label_anchor="start")

    d.text(700, 124, "Prohibido: dependencias inversas", size=9.6, fill="var(--accent)")
    d.text(700, 138, "ArchUnit las detecta en CI", size=9.6, fill="var(--accent)")

    return d


# ---------------------------------------------------------------------------
# CD-01 · Red comercial y contratos
# ---------------------------------------------------------------------------
@builder(
    "cd-01",
    "El partner es el cliente y el sujeto de crédito. El contrato cuelga del partner y del fabricante; sus reglas y compromisos viven dentro del mismo agregado, por eso las composiciones tienen diamante relleno.",
    "Clases",
    "Red comercial y contratos",
)
def cd_01():
    d = Diagram(
        980,
        448,
        "CD-01 · Red comercial y contratos — partner, contrato, reglas y compromiso",
        "Diagrama de clases UML: Partner, PartnerContact, PartnerAddress, EndCustomer, Contract, ContractRule y ContractCommitment",
    )
    d.class_box("partner", 24, 46, 210, "Partner", "«agregado raíz»",
                ["id: UUID", "code", "legalName", "type: PartnerType", "tier", "status",
                 "creditLimit: Money", "paymentTerms", "riskStatus"], kind="root")
    d.class_box("contract", 380, 46, 240, "Contract", "«agregado raíz»",
                ["id: UUID", "manufacturerId", "code", "type: ContractType", "status",
                 "currency", "validFrom", "validTo", "autoRenew"], kind="root")
    d.class_box("rule", 700, 46, 216, "ContractRule", "«entidad»",
                ["id: UUID", "ruleType", "scope", "valueJson", "priority", "stackable"], kind="entity")
    d.class_box("contact", 24, 276, 186, "PartnerContact", "«entidad»",
                ["id", "name", "email", "phone", "role"], kind="entity")
    d.class_box("address", 224, 276, 186, "PartnerAddress", "«entidad»",
                ["id", "type: FISCAL | SHIPPING", "line1", "city", "country"], kind="entity")
    d.class_box("endcustomer", 424, 276, 180, "EndCustomer", "«entidad»",
                ["id", "resellerId", "legalName", "taxId", "segment", "country"], kind="entity")
    d.class_box("commitment", 700, 276, 216, "ContractCommitment", "«entidad»",
                ["id", "periodStart", "periodEnd", "minimumAmount", "consumedAmount", "status"], kind="entity")

    d.relation("partner", "contract", sa="r", sb="l", ta=0.5, tb=0.5, kind="comp",
               m_a="1", m_b="0..*", label="contratos", label_pos=(307, 122))
    d.relation("partner", "contact", sa="b", sb="t", ta=0.33, tb=0.36, kind="comp", m_b="0..*")
    d.relation("partner", "address", sa="b", sb="t", ta=0.75, tb=0.35, kind="comp", m_b="0..*",
               pos_b=(305, 262))
    d.relation("partner", "endcustomer", sa="b", sb="t", ta=0.98, tb=0.55, kind="comp", m_b="0..*",
               pos_b=(520, 262))
    d.relation("contract", "rule", sa="r", sb="l", ta=0.4, tb=0.5, kind="comp", m_b="0..*")
    d.relation("contract", "commitment", sa="b", sb="t", ta=0.82, tb=0.5, kind="comp", m_b="0..*")
    return d


# ---------------------------------------------------------------------------
# CD-02 · Fabricantes y proveedores
# ---------------------------------------------------------------------------
@builder(
    "cd-02",
    "Manufacturer y Supplier son dos agregados distintos. La autorización y la certificación habilitan la venta por territorio, segmento y vigencia; el costo del proveedor vive en SupplierProduct y nunca se expone al reseller.",
    "Clases",
    "Fabricantes y proveedores",
)
def cd_02():
    d = Diagram(
        980,
        446,
        "CD-02 · Fabricantes y proveedores — habilitación comercial y costo de aprovisionamiento",
        "Diagrama de clases UML: Manufacturer, ManufacturerProgram, ManufacturerAuthorization, Certification, Supplier, SupplierProduct y SupplierPurchaseOrder",
    )
    d.class_box("man", 24, 46, 200, "Manufacturer", "«agregado raíz»",
                ["id: UUID", "code", "legalName", "brandName", "status", "country", "website"], kind="root")
    d.class_box("sup", 470, 46, 200, "Supplier", "«agregado raíz»",
                ["id: UUID", "legalName", "type: SupplierType", "status", "country", "taxId"], kind="root")
    d.class_box("spo", 740, 46, 214, "SupplierPurchaseOrder", "«entidad»",
                ["id", "supplierId", "orderId", "status", "currency", "total: Money",
                 "requestedDate", "externalRef"], kind="entity")

    d.class_box("program", 24, 252, 190, "ManufacturerProgram", "«entidad»",
                ["id", "code", "name", "tier", "validFrom", "validTo"], kind="entity")
    d.class_box("auth", 222, 252, 214, "ManufacturerAuthorization", "«entidad»",
                ["id", "partnerId", "authorizationType", "territory", "segment", "status",
                 "validFrom", "validTo"], kind="entity")
    d.class_box("cert", 452, 252, 190, "Certification", "«entidad»",
                ["id", "partnerId", "code", "status", "validFrom", "validTo"], kind="entity")
    d.class_box("item", 700, 252, 200, "SupplierProduct", "«entidad»",
                ["skuId", "supplierSku", "unitCost: Money", "leadTimeDays", "minimumQuantity", "status"],
                kind="entity")

    d.relation("man", "program", sa="b", sb="t", ta=0.32, tb=0.38, kind="comp", m_b="0..*")
    d.relation("man", "auth", sa="b", sb="t", ta=0.70, tb=0.25, kind="comp", m_b="0..*",
               pos_b=(300, 238))
    d.relation("man", "cert", sa="b", sb="t", ta=0.95, tb=0.35, kind="comp", m_b="0..*",
               pos_b=(520, 238))
    d.relation("sup", "spo", sa="r", sb="l", ta=0.5, tb=0.5, kind="comp", m_b="0..*")
    d.relation("sup", "item", sa="b", sb="t", ta=0.45, tb=0.5, kind="comp", m_b="0..*",
               pos_b=(806, 238))
    return d


# ---------------------------------------------------------------------------
# CD-03 · Catalogo, productos y SKU
# ---------------------------------------------------------------------------
@builder(
    "cd-03",
    "Product es la raíz; el SKU es la unidad vendible y pertenece a un solo producto y fabricante. El precio no aparece en ninguna clase de este diagrama: se calcula en pricing. BundleItem apunta a SKU y el agregado impide que un bundle se contenga a sí mismo.",
    "Clases",
    "Catálogo, productos y SKU",
)
def cd_03():
    d = Diagram(
        980,
        556,
        "CD-03 · Catálogo, productos y SKU — la unidad vendible y sus atributos",
        "Diagrama de clases UML: Catalog, Category, Product, Sku, ProductAttribute, SkuAttributeValue, Bundle y BundleItem",
    )
    d.class_box("catalog", 24, 46, 180, "Catalog", "«agregado raíz»",
                ["id", "name", "status", "defaultCurrency", "defaultLocale"], kind="root")
    d.class_box("category", 250, 46, 190, "Category", "«entidad»",
                ["id", "parentId", "name", "path", "status"], kind="entity")
    d.class_box("product", 520, 46, 214, "Product", "«agregado raíz»",
                ["id", "manufacturerId", "categoryId", "type: ProductType", "name", "status",
                 "publishedAt"], kind="root")

    d.class_box("attribute", 24, 252, 196, "ProductAttribute", "«entidad»",
                ["id", "name", "type", "unit", "filterable"], kind="entity")
    d.class_box("sku", 430, 252, 190, "Sku", "«entidad»",
                ["id", "skuCode", "uom", "status", "taxCategory", "licenseType", "termMonths"],
                kind="entity")
    d.class_box("bundle", 700, 252, 168, "Bundle", "«entidad»",
                ["id", "name", "status"], kind="entity")

    d.class_box("value", 24, 424, 196, "SkuAttributeValue", "«entidad»",
                ["skuId", "attributeId", "value", "normalizedValue"], kind="entity")
    d.class_box("bundleitem", 700, 392, 168, "BundleItem", "«entidad»",
                ["bundleId", "skuId", "quantity"], kind="entity")

    d.relation("catalog", "category", sa="r", sb="l", ta=0.5, tb=0.5, kind="comp", m_b="0..*")
    d.relation("category", "product", sa="r", sb="l", ta=0.5, tb=0.5, kind="assoc", m_b="0..*")
    d.relation("product", "attribute", sa="b", sb="t", ta=0.12, tb=0.5, kind="comp", m_b="0..*",
               pos_b=(120, 236))
    d.relation("product", "sku", sa="b", sb="t", ta=0.42, tb=0.5, kind="comp", m_b="0..*",
               pos_b=(508, 236))
    d.relation("product", "bundle", sa="b", sb="t", ta=0.92, tb=0.5, kind="comp", m_b="0..*",
               pos_b=(795, 234))
    d.relation("sku", "value", sa="l", sb="r", ta=0.72, tb=0.5, kind="comp", m_b="0..*",
               pos_b=(236, 492))
    d.relation("bundle", "bundleitem", sa="b", sb="t", ta=0.5, tb=0.5, kind="comp", m_b="0..*")
    d.relation("bundleitem", "sku", sa="l", sb="r", ta=0.5, tb=0.86, kind="assoc",
               m_a="0..*", m_b="1", pos_a=(662, 436))
    d.relation("value", "attribute", sa="t", sb="b", ta=0.5, tb=0.55, kind="dep", m_b="0..*")
    return d


# ---------------------------------------------------------------------------
# CD-04 · Pricing y descuentos
# ---------------------------------------------------------------------------
@builder(
    "cd-04",
    "PriceCalculation es un registro inmutable: guarda la versión de la lista, el desglose, la vigencia y el hash de sus entradas (inputsHash), de modo que cualquier precio pueda explicarse, reproducirse o auditarse. El descuento que supera el tope de la política no se aplica sin aprobación y la IA nunca calcula precios.",
    "Clases",
    "Pricing y descuentos",
)
def cd_04():
    d = Diagram(
        980,
        536,
        "CD-04 · Pricing y descuentos — precio explicable, reglas y aprobaciones",
        "Diagrama de clases UML: PriceList, PriceListItem, PriceRule, PriceCalculation, Money, DiscountPolicy y DiscountRequest",
    )
    d.class_box("list", 24, 46, 204, "PriceList", "«agregado raíz»",
                ["id: UUID", "manufacturerId", "contractId", "name", "currency", "validFrom",
                 "validTo", "status", "version"], kind="root")
    d.class_box("calc", 330, 46, 264, "PriceCalculation", "«registro inmutable»",
                ["id: UUID", "partnerId · skuId", "quantity · termMonths", "currency",
                 "basePrice: Money", "discountTotal: Money", "finalPrice: Money",
                 "breakdownJson", "priceListVersion", "validUntil", "inputsHash"],
                kind="entity")
    d.class_box("money", 640, 46, 180, "Money", "«objeto de valor»",
                ["amount: BigDecimal", "currency: Currency"], kind="vo")
    d.class_box("item", 24, 276, 204, "PriceListItem", "«entidad»",
                ["id", "skuId", "listPrice: Money", "minimumQuantity", "termMonths",
                 "priceBasis · priority"], kind="entity")
    d.class_box("rule", 248, 276, 208, "PriceRule", "«entidad»",
                ["id", "ruleType", "conditionsJson", "adjustmentType · value", "priority",
                 "stackable", "validFrom"], kind="entity")
    d.class_box("policy", 640, 172, 204, "DiscountPolicy", "«entidad»",
                ["id", "manufacturerId", "partnerTier", "maxPercent", "requiresApprovalAbove",
                 "status"], kind="entity")
    d.class_box("request", 640, 352, 232, "DiscountRequest", "«entidad»",
                ["id", "quoteId · quoteVersionId", "requestedBy", "requestedPercent", "reason",
                 "status", "approverId", "decidedAt"], kind="entity")

    d.relation("list", "item", sa="b", sb="t", ta=0.33, tb=0.33, kind="comp", m_b="0..*")
    d.relation("list", "rule", sa="b", sb="t", ta=0.88, tb=0.25, kind="comp", m_b="0..*")
    d.relation("calc", "list", sa="l", sb="r", ta=0.5, tb=0.5, kind="dep")
    d.relation("calc", "money", sa="r", sb="l", ta=0.2, tb=0.5, kind="dep")
    d.relation("request", "policy", sa="t", sb="b", ta=0.4, tb=0.45, kind="dep",
               label="si supera requiresApprovalAbove", label_pos=(744, 337))

    d.note(24, 442, 430, [
        "PriceCalculation es inmutable y anterior a impuestos: guarda priceListVersion,",
        "breakdownJson, validUntil, inputsHash y el desglose de cada regla.",
        "El impuesto se congela en QuoteLine/SalesOrderLine/InvoiceLine.",
        "La IA no calcula precios: consulta este registro y lo explica.",
    ])
    return d


# ---------------------------------------------------------------------------
# CD-05 · Inventario y disponibilidad
# ---------------------------------------------------------------------------
@builder(
    "cd-05",
    "El ATP no es un número suelto: se deriva de onHand, reservado, asignado y safetyStock, y cada AvailabilityPromise declara su fuente y su observedAt. Las reservas expiran y liberan stock con evento.",
    "Clases",
    "Inventario y disponibilidad",
)
def cd_05():
    d = Diagram(
        980,
        456,
        "CD-05 · Inventario y disponibilidad — stock por nodo, reservas y ATP con evidencia",
        "Diagrama de clases UML: InventoryNode, StockItem, StockReservation, StockMovement y AvailabilityPromise",
    )
    d.class_box("node", 24, 46, 200, "InventoryNode", "«agregado raíz»",
                ["id: UUID", "type: WAREHOUSE | DROP_SHIP", "name", "country", "status"], kind="root")
    d.class_box("stock", 330, 46, 224, "StockItem", "«entidad»",
                ["id: UUID", "nodeId · skuId", "onHand", "reserved", "allocated", "safetyStock",
                 "availableToPromise", "version"], kind="entity")
    d.class_box("ap", 630, 46, 250, "AvailabilityPromise", "«entidad»",
                ["id", "skuId · nodeId", "atp", "leadTimeDays", "backorderAllowed", "source",
                 "observedAt"], kind="entity")
    d.class_box("reservation", 300, 290, 224, "StockReservation", "«entidad»",
                ["id", "orderId · orderLineId", "quantity", "status", "expiresAt"], kind="entity")
    d.class_box("movement", 560, 290, 214, "StockMovement", "«entidad»",
                ["id", "type", "quantity", "referenceType · referenceId", "occurredAt"], kind="entity")

    d.relation("node", "stock", sa="r", sb="l", ta=0.55, tb=0.37, kind="comp", m_b="0..*")
    d.relation("stock", "ap", sa="r", sb="l", ta=0.46, tb=0.42, kind="assoc",
               m_a="1", m_b="0..*", label="promesas", label_pos=(592, 108))
    d.relation("stock", "reservation", sa="b", sb="t", ta=0.30, tb=0.45, kind="comp", m_b="0..*")
    d.relation("stock", "movement", sa="b", sb="t", ta=0.90, tb=0.35, kind="comp", m_b="0..*")

    d.note(24, 190, 196, [
        "onHand ≥ reserved +",
        "allocated + safetyStock,",
        "o backorder explícito.",
        "ATP siempre con source",
        "y observedAt.",
    ])
    return d


# ---------------------------------------------------------------------------
# CD-06 · Carrito y cotizacion
# ---------------------------------------------------------------------------
@builder(
    "cd-06",
    "Quote es la raíz y cada QuoteVersion es una foto inmutable de líneas, precios y vigencia. Cambiar precio, cantidad, término o condición crea una versión nueva; la versión aceptada se convierte en orden una sola vez.",
    "Clases",
    "Carrito y cotización versionada",
)
def cd_06():
    d = Diagram(
        980,
        506,
        "CD-06 · Carrito y cotización — versiones inmutables, aprobación y vigencia",
        "Diagrama de clases UML: Cart, CartLine, Quote, QuoteVersion, QuoteLine y QuoteApproval",
    )
    d.class_box("cart", 24, 46, 190, "Cart", "«agregado raíz»",
                ["id: UUID", "partnerId · endCustomerId", "currency", "status", "expiresAt",
                 "version"], kind="root")
    d.class_box("cartline", 24, 262, 200, "CartLine", "«entidad»",
                ["id", "skuId", "quantity", "termMonths", "priceCalculationId", "status"], kind="entity")
    d.class_box("quote", 300, 46, 200, "Quote", "«agregado raíz»",
                ["id: UUID", "partnerId · endCustomerId", "currency", "status", "currentVersion",
                 "expiresAt", "createdBy"], kind="root")
    d.class_box("version", 560, 46, 240, "QuoteVersion", "«entidad»",
                ["id: UUID", "versionNumber", "status", "subtotal · discountTotal", "taxTotal · total",
                 "validUntil", "snapshotHash", "createdAt"], kind="entity")
    d.class_box("approval", 330, 276, 212, "QuoteApproval", "«entidad»",
                ["id", "quoteVersionId", "approverId", "status", "reason", "decidedAt"], kind="entity")
    d.class_box("line", 560, 276, 236, "QuoteLine", "«entidad»",
                ["id", "skuId", "quantity · termMonths", "unitPrice", "discountAmount · taxAmount",
                 "total", "priceCalculationId", "availabilitySnapshotId"], kind="entity")

    d.relation("cart", "cartline", sa="b", sb="t", ta=0.50, tb=0.47, kind="comp", m_b="0..*")
    d.relation("quote", "version", sa="r", sb="l", ta=0.42, tb=0.386, kind="comp", m_b="0..*")
    d.relation("quote", "approval", sa="b", sb="t", ta=0.55, tb=0.38, kind="comp", m_b="0..*")
    d.relation("version", "line", sa="b", sb="t", ta=0.50, tb=0.50, kind="comp", m_b="0..*")

    d.note(24, 430, 500, [
        "Cada línea congela priceCalculationId y availabilitySnapshotId.",
        "Si cambia precio, cantidad, término o condición → nueva versión.",
        "Una versión SENT no se edita; CONVERTED ocurre una sola vez.",
    ])
    return d


# ---------------------------------------------------------------------------
# CD-07 · Orden, PO y fulfillment
# ---------------------------------------------------------------------------
@builder(
    "cd-07",
    "La orden congela precio, moneda y condiciones al confirmarse, se identifica por idempotencyKey y guarda su propio historial de estados. La PO del cliente es un documento de referencia; la orden interna sigue siendo la fuente de verdad.",
    "Clases",
    "Orden, PO y fulfillment",
)
def cd_07():
    d = Diagram(
        980,
        480,
        "CD-07 · Orden, PO y fulfillment — estado, líneas, historial y reserva",
        "Diagrama de clases UML: SalesOrder, SalesOrderLine, PurchaseOrder, OrderFulfillment y OrderStatusHistory",
    )
    d.class_box("order", 250, 46, 268, "SalesOrder", "«agregado raíz»",
                ["id: UUID", "partnerId · endCustomerId", "quoteId · customerPoId", "status",
                 "currency", "total: Money", "fxRate · fxRateDate · fxSource", "creditStatus",
                 "idempotencyKey", "version"], kind="root")
    d.class_box("po", 700, 46, 244, "PurchaseOrder", "«entidad»",
                ["id", "type: CUSTOMER | SUPPLIER", "poNumber", "supplierId", "status",
                 "currency · total", "requestedDate · externalRef"], kind="entity")
    d.class_box("line", 24, 286, 220, "SalesOrderLine", "«entidad»",
                ["id", "skuId", "quantity · termMonths", "unitPrice", "taxRate", "total",
                 "reservationId", "status"], kind="entity")
    d.class_box("fulfillment", 280, 286, 215, "OrderFulfillment", "«entidad»",
                ["id", "type: STOCK | DROP_SHIP", "supplierId · inventoryNodeId", "shipmentId",
                 "status"], kind="entity")
    d.class_box("history", 520, 286, 232, "OrderStatusHistory", "«entidad»",
                ["id", "fromStatus · toStatus", "reason", "actorId", "occurredAt"], kind="entity")

    d.relation("order", "po", sa="r", sb="l", kind="assoc", m_b="0..1",
               label="PO del cliente", label_pos=(609, 110))
    d.relation("order", "line", sa="b", sb="t", ta=0.24, tb=0.55, kind="comp", m_b="1..*")
    d.relation("order", "fulfillment", sa="b", sb="t", ta=0.60, tb=0.50, kind="comp", m_b="0..*")
    d.relation("order", "history", sa="b", sb="t", ta=0.92, tb=0.42, kind="comp", m_b="0..*")
    return d


# ---------------------------------------------------------------------------
# CD-08 · Suscripciones y renovaciones
# ---------------------------------------------------------------------------
@builder(
    "cd-08",
    "La suscripción es el contrato de término con el fabricante: los asientos cambian con fecha efectiva y prorrateo, el entitlement debe reconciliarse con el fabricante y cada renovación ocurre una sola vez por periodo.",
    "Clases",
    "Suscripciones y renovaciones",
)
def cd_08():
    d = Diagram(
        980,
        478,
        "CD-08 · Suscripciones y renovaciones — asientos, entitlement y prorrateo",
        "Diagrama de clases UML: Subscription, SeatChange, Entitlement y Renewal",
    )
    d.class_box("sub", 340, 46, 268, "Subscription", "«agregado raíz»",
                ["id: UUID", "partnerId · skuId", "quantity", "termMonths", "startDate · endDate",
                 "autoRenew", "status", "manufacturerSubscriptionId"], kind="root")
    d.class_box("seat", 24, 300, 214, "SeatChange", "«entidad»",
                ["id", "effectiveDate", "delta · quantityAfter", "prorationAmount: Money",
                 "status"], kind="entity")
    d.class_box("ent", 300, 300, 234, "Entitlement", "«entidad»",
                ["id", "manufacturerEntitlementId", "seats", "status", "activatedAt · expiresAt"],
                kind="entity")
    d.class_box("renewal", 640, 300, 236, "Renewal", "«agregado raíz»",
                ["id", "dueDate", "status", "quoteId · orderId", "initiatedAt · completedAt"],
                kind="root")

    d.relation("sub", "seat", sa="b", sb="t", ta=0.12, tb=0.50, kind="comp", m_b="0..*")
    d.relation("sub", "ent", sa="b", sb="t", ta=0.42, tb=0.50, kind="comp", m_b="0..*")
    d.relation("sub", "renewal", sa="b", sb="t", ta=0.85, tb=0.50, kind="comp", m_b="0..*")

    d.note(24, 74, 276, [
        "Activar exige entitlement",
        "reconciliado con el fabricante.",
        "Cancelar solo en la ventana",
        "permitida por fabricante/contrato.",
        "Renovar una sola vez por periodo.",
        "Tras 5 intentos fallidos pasa a",
        "PROVISIONING_FAILED, sin cargo.",
        "Una discrepancia emite",
        "ReconciliationMismatch.",
    ])
    return d


# ---------------------------------------------------------------------------
# CD-09 · Facturacion
# ---------------------------------------------------------------------------
@builder(
    "cd-09",
    "El marketplace guarda el documento comercial y su conciliación; la factura fiscal se emite en el ERP. Una factura emitida no se modifica: se corrige con nota crédito. La suma de líneas cuadra con subtotal, impuestos y total, el residuo de redondeo queda trazado y una factura en otra moneda congela tipo de cambio, fecha y fuente.",
    "Clases",
    "Facturación y nota crédito",
)
def cd_09():
    d = Diagram(
        980,
        482,
        "CD-09 · Facturación — factura, líneas, nota crédito y aplicación de pagos",
        "Diagrama de clases UML: Invoice, InvoiceLine, CreditNote y PaymentAllocation",
    )
    d.class_box("invoice", 330, 46, 290, "Invoice", "«agregado raíz»",
                ["id: UUID", "sourceType · sourceId", "orderId · subscriptionId · seatChangeId · renewalId",
                 "partnerId · invoiceNumber", "status", "currency",
                 "subtotal · taxTotal · roundingTotal", "total: Money",
                 "fxRate · fxRateDate · fxSource", "issuedAt · dueAt", "externalRef"], kind="root")
    d.class_box("line", 24, 290, 232, "InvoiceLine", "«entidad»",
                ["id", "orderLineId", "description", "quantity · unitPrice", "taxRate · taxAmount",
                 "roundingAdjustment", "total"], kind="entity")
    d.class_box("note", 300, 290, 220, "CreditNote", "«entidad»",
                ["id", "reason", "amount: Money", "currency", "status", "issuedAt"], kind="entity")
    d.class_box("alloc", 574, 290, 240, "PaymentAllocation", "«entidad»",
                ["id", "paymentReference", "amount: Money", "allocatedAt"], kind="entity")

    d.relation("invoice", "line", sa="b", sb="t", ta=0.15, tb=0.50, kind="comp", m_b="1..*")
    d.relation("invoice", "note", sa="b", sb="t", ta=0.50, tb=0.50, kind="comp", m_b="0..*")
    d.relation("invoice", "alloc", sa="b", sb="t", ta=0.85, tb=0.50, kind="comp", m_b="0..*")

    d.note(660, 60, 296, [
        "La factura fiscal se emite en ERP;",
        "aquí vive el documento comercial.",
        "Emitida no se modifica: se corrige",
        "con nota crédito.",
        "Una factura tiene un solo origen: ORDER, SUBSCRIPTION, SEAT_CHANGE o RENEWAL.",
        "No se factura una orden no confirmada.",
        "Otra moneda congela fxRate, fxRateDate",
        "y fxSource; el residuo queda en",
        "roundingAdjustment de cada línea.",
    ])
    return d


# ---------------------------------------------------------------------------
# CD-10 · Logistica
# ---------------------------------------------------------------------------
@builder(
    "cd-10",
    "El envío es un agregado con líneas, eventos de tracking y prueba de entrega. El serial es la unidad trazable: no puede viajar en dos envíos activos y un RMA siempre exige orden, serial y evidencia.",
    "Clases",
    "Logística, seriales y RMA",
)
def cd_10():
    d = Diagram(
        980,
        610,
        "CD-10 · Logística — despacho, tracking, seriales, POD y devoluciones",
        "Diagrama de clases UML: Shipment, ShipmentLine, TrackingEvent, ProofOfDelivery, Serial y Rma",
    )
    d.class_box("shipment", 250, 46, 270, "Shipment", "«agregado raíz»",
                ["id: UUID", "orderId", "carrier · trackingNumber", "status", "shippedAt · deliveredAt",
                 "version"], kind="root")
    d.class_box("line", 40, 266, 204, "ShipmentLine", "«entidad»",
                ["id", "orderLineId", "quantity", "serialId"], kind="entity")
    d.class_box("tracking", 270, 266, 204, "TrackingEvent", "«entidad»",
                ["id", "code", "description", "occurredAt", "source"], kind="entity")
    d.class_box("pod", 500, 266, 196, "ProofOfDelivery", "«entidad»",
                ["id", "receivedBy", "documentUrl", "deliveredAt"], kind="entity")
    d.class_box("serial", 40, 430, 224, "Serial", "«entidad»",
                ["id", "skuId", "serialNumber", "status", "warehouseId", "warrantyStart · warrantyEnd"],
                kind="entity")
    d.class_box("rma", 300, 430, 232, "Rma", "«agregado raíz»",
                ["id: UUID", "orderId · serialId", "reason", "status", "resolution", "createdAt"],
                kind="root")

    d.relation("shipment", "line", sa="b", sb="t", ta=0.20, tb=0.50, kind="comp", m_b="1..*")
    d.relation("shipment", "tracking", sa="b", sb="t", ta=0.50, tb=0.50, kind="comp", m_b="0..*")
    d.relation("shipment", "pod", sa="b", sb="t", ta=0.80, tb=0.50, kind="comp", m_b="0..1")
    d.relation("line", "serial", sa="b", sb="t", ta=0.50, tb=0.50, kind="assoc", m_a="0..1", m_b="1")
    d.relation("serial", "rma", sa="r", sb="l", kind="assoc", m_b="0..*")

    d.note(580, 420, 380, [
        "Un serial no puede estar en dos envíos activos.",
        "No se entrega más cantidad que la despachada.",
        "La entrega parcial actualiza la orden; no la cierra.",
        "ShipmentDelivered → orden y facturación (evento).",
    ])
    return d


# ---------------------------------------------------------------------------
# CD-11 · Identidad, acceso y auditoria
# ---------------------------------------------------------------------------
@builder(
    "cd-11",
    "Todo registro comercial pertenece a un tenant. El usuario se autentica contra el IdP, la política de acceso evalúa rol, recurso, acción y condición, y toda acción sensible deja un AuditEvent append-only con actor y correlación.",
    "Clases",
    "Identidad, acceso y auditoría",
)
def cd_11():
    d = Diagram(
        980,
        492,
        "CD-11 · Identidad, acceso y auditoría — tenant, roles, política y evidencia",
        "Diagrama de clases UML: Tenant, UserAccount, Role, Permission, ApiCredential, AccessPolicy y AuditEvent",
    )
    d.class_box("tenant", 24, 46, 214, "Tenant", "«agregado raíz»",
                ["id: UUID", "code", "name", "type: NEXSYS | RESELLER", "status", "parentId",
                 "currency · timezone", "version"], kind="root")
    d.class_box("user", 280, 46, 216, "UserAccount", "«entidad»",
                ["id", "tenantId", "email", "displayName", "status", "idpSubject"], kind="entity")
    d.class_box("role", 546, 46, 156, "Role", "«entidad»",
                ["id", "code", "name"], kind="entity")
    d.class_box("permission", 762, 46, 190, "Permission", "«entidad»",
                ["id", "resource", "action"], kind="entity")
    d.class_box("credential", 280, 252, 216, "ApiCredential", "«entidad»",
                ["clientId", "secretHash", "scopes", "expiresAt"], kind="entity")
    d.class_box("policy", 546, 206, 240, "AccessPolicy", "«agregado raíz»",
                ["id", "role · resource · action", "conditionJson", "effect", "tenantId"], kind="root")
    d.class_box("audit", 24, 300, 236, "AuditEvent", "«registro append-only»",
                ["id · tenantId", "actorId · action", "resourceType · resourceId", "beforeJson · afterJson",
                 "correlationId", "occurredAt"], kind="entity")

    d.relation("tenant", "user", sa="r", sb="l", ta=0.45, tb=0.45, kind="comp", m_b="1..*")
    d.relation("tenant", "credential", sa="b", sb="t", ta=0.62, tb=0.50, kind="comp", m_b="0..*")
    d.relation("user", "role", sa="r", sb="l", ta=0.50, tb=0.74, kind="assoc", m_b="0..*")
    d.relation("role", "permission", sa="r", sb="l", ta=0.50, tb=0.50, kind="assoc", m_b="0..*")
    d.relation("policy", "role", sa="t", sb="b", ta=0.40, tb=0.62, kind="dep")
    d.relation("audit", "tenant", sa="t", sb="b", ta=0.45, tb=0.50, kind="dep",
               label="tenantId · actorId", label_pos=(141, 272))

    d.note(296, 392, 640, [
        "Un usuario pertenece a un tenant; su acceso a otro exige membresía explícita.",
        "Un reseller no puede leer precios, órdenes ni clientes de otro reseller.",
        "Un actor no puede aprobar su propia excepción de precio.",
    ])
    return d


# ---------------------------------------------------------------------------
# CD-12 · Integracion y confiabilidad
# ---------------------------------------------------------------------------
@builder(
    "cd-12",
    "Tres mecanismos sostienen la integración: outbox escrito en el mismo commit que el cambio de negocio (con versión de evento, próximo intento y bloqueo para que el relay sea reclamable), inbox que deduplica por consumidor y mensaje, e idempotencia por tenant y operación. El endpoint externo y su mapping se versionan.",
    "Clases",
    "Integración y confiabilidad",
)
def cd_12():
    d = Diagram(
        980,
        490,
        "CD-12 · Integración y confiabilidad — outbox, inbox, idempotencia y endpoints",
        "Diagrama de clases UML: IntegrationEndpoint, MappingRule, OutboxEvent, IdempotencyRecord e InboxMessage",
    )
    d.class_box("endpoint", 24, 46, 230, "IntegrationEndpoint", "«agregado raíz»",
                ["id: UUID", "system: ERP | CRM | ...", "name", "baseUrl · authType", "status",
                 "syncCheckpoint"], kind="root")
    d.class_box("mapping", 294, 46, 196, "MappingRule", "«entidad»",
                ["id", "sourceType · targetType", "mappingJson", "version"], kind="entity")
    d.class_box("outbox", 540, 46, 246, "OutboxEvent", "«entidad»",
                ["id: UUID", "tenantId", "aggregateType · aggregateId", "aggregateVersion",
                 "eventType · eventVersion", "correlationId · causationId", "payload · occurredAt",
                 "publishedAt · status", "retryCount · nextAttemptAt", "lockedUntil · lastError"], kind="entity")
    d.class_box("idem", 24, 262, 230, "IdempotencyRecord", "«entidad»",
                ["key · tenantId", "operation", "requestHash", "responseStatus · responseBody", "expiresAt"], kind="entity")
    d.class_box("inbox", 540, 310, 246, "InboxMessage", "«entidad»",
                ["id", "messageId · consumer", "receivedAt", "processedAt", "status", "error"], kind="entity")

    d.relation("endpoint", "mapping", sa="r", sb="l", ta=0.50, tb=0.50, kind="comp", m_b="0..*",
               pos_b=(286, 96))
    d.arrow([(663, 272), (663, 310)], label="se publica al menos una vez", at=(672, 296), label_anchor="start")

    d.note(294, 262, 228, [
        "Outbox: mismo commit que",
        "el cambio de negocio; sobre con",
        "correlationId, causationId y aggregateVersion.",
        "El relay respeta el orden por agregado.",
        "Inbox: deduplica por",
        "(consumer, messageId).",
        "Idempotency: clave única",
        "por tenant y operación.",
        "Discrepancia de reconciliación",
        "emite ReconciliationMismatch.",
    ])
    return d


# ---------------------------------------------------------------------------
# SM-01 · QuoteVersion
# ---------------------------------------------------------------------------
@builder(
    "sm-01",
    "La versión es inmutable: solo cambia de estado. Un vencimiento o una nueva versión la sacan del camino; CONVERTED es terminal y ocurre una sola vez por versión.",
    "Estados",
    "QuoteVersion — cotización",
)
def sm_01():
    d = Diagram(
        980,
        470,
        "SM-01 · QuoteVersion — estados de una versión de cotización",
        "Maquina de estados UML de QuoteVersion: DRAFT, PENDING_APPROVAL, APPROVED, SENT, ACCEPTED, CONVERTED y alternos",
    )
    d.initial("init", 36, 115)
    d.state("draft", 62, 92, 104, 46, "DRAFT")
    d.state("pending", 240, 92, 176, 46, "PENDING_APPROVAL")
    d.state("approved", 486, 92, 130, 46, "APPROVED")
    d.state("sent", 676, 92, 108, 46, "SENT")
    d.state("cancelled", 62, 246, 124, 44, "CANCELLED")
    d.state("rejected", 240, 246, 146, 44, "REJECTED")
    d.state("superseded", 420, 246, 160, 44, "SUPERSEDED")
    d.state("expired", 608, 246, 128, 44, "EXPIRED")
    d.state("accepted", 700, 386, 128, 46, "ACCEPTED")
    d.state("converted", 440, 386, 140, 46, "CONVERTED")
    d.final("fin", 404, 409)

    d.transition("init", "draft")
    d.transition("draft", "pending", label="solicita", at=(203, 104))
    d.transition("pending", "approved", label="aprueba", at=(451, 104))
    d.transition("pending", "rejected", label="rechaza", at=(308, 196), label_anchor="start")
    d.transition("approved", "sent", label="envía", at=(645, 104))
    d.transition("draft", "cancelled", label="anula", at=(100, 196), label_anchor="end")
    d.transition("rejected", "draft", via=[(206, 270)], dashed=True, label="corrige",
                 at=(214, 214), label_anchor="start")
    d.transition("sent", "expired", label="vence (validUntil)", at=(655, 200), label_anchor="end")
    d.transition("sent", "superseded", label="nueva versión", at=(560, 196), label_anchor="end")
    d.transition("sent", "accepted", label="acepta", at=(762, 306), label_anchor="start")
    d.transition("accepted", "converted", label="convierte (1 vez)", at=(642, 398))
    d.transition("converted", "fin")

    d.note(62, 344, 330, [
        "Una versión SENT no se edita: se versiona.",
        "Convertir dos veces la misma versión se rechaza.",
        "EXPIRED no convierte; SUPERSEDED apunta a la nueva.",
    ])
    return d


# ---------------------------------------------------------------------------
# SM-02 · SalesOrder
# ---------------------------------------------------------------------------
@builder(
    "sm-02",
    "Confirmar exige crédito validado y ATP reservado; una vez facturada, la orden no se cancela sin nota crédito. La entrega parcial actualiza la orden pero no la cierra.",
    "Estados",
    "SalesOrder — orden de venta",
)
def sm_02():
    d = Diagram(
        980,
        540,
        "SM-02 · SalesOrder — estados de la orden de venta",
        "Maquina de estados UML de SalesOrder: DRAFT, PENDING_VALIDATION, CONFIRMED, ALLOCATED, PARTIALLY_FULFILLED, FULFILLED, INVOICED y CLOSED con alternos",
    )
    d.initial("init", 30, 100)
    d.state("draft", 54, 78, 92, 44, "DRAFT")
    d.state("pending", 190, 78, 178, 44, "PENDING_VALIDATION")
    d.state("confirmed", 408, 78, 118, 44, "CONFIRMED")
    d.state("allocated", 566, 78, 112, 44, "ALLOCATED")
    d.state("hold", 170, 208, 124, 44, "ON_HOLD")
    d.state("backorder", 320, 208, 150, 44, "BACKORDER")
    d.state("partial", 704, 208, 184, 44, "PARTIALLY_FULFILLED")
    d.state("cancelled", 54, 340, 130, 44, "CANCELLED")
    d.state("returned", 500, 340, 120, 44, "RETURNED")
    d.state("fulfilled", 704, 340, 116, 44, "FULFILLED")
    d.state("closed", 500, 462, 104, 44, "CLOSED")
    d.state("invoiced", 704, 462, 116, 44, "INVOICED")
    d.final("fin", 474, 484)

    d.transition("init", "draft")
    d.transition("draft", "pending", label="envía", at=(168, 92))
    d.transition("pending", "confirmed", label="valida", at=(388, 92))
    d.transition("pending", "hold", label="crédito bloqueado", at=(238, 170), label_anchor="start")
    d.transition("pending", "backorder", label="sin ATP", at=(403, 178), label_anchor="start")
    d.transition("hold", "confirmed", label="crédito liberado", at=(378, 198), label_anchor="start")
    d.transition("backorder", "allocated", label="llega stock", at=(506, 216), label_anchor="start")
    d.transition("confirmed", "allocated", label="asigna", at=(546, 92))
    d.transition("allocated", "partial", label="entrega parcial", at=(748, 174), label_anchor="start")
    d.transition("allocated", "fulfilled", via=[(940, 100), (940, 362)], label="entrega total",
                 at=(930, 160), label_anchor="end")
    d.transition("partial", "fulfilled", label="última entrega", at=(770, 302), label_anchor="start")
    d.transition("fulfilled", "invoiced", label="factura", at=(770, 428), label_anchor="start")
    d.transition("fulfilled", "returned", label="RMA", at=(660, 354))
    d.transition("returned", "closed", label="nota crédito", at=(568, 430), label_anchor="start")
    d.transition("invoiced", "closed", label="paga", at=(654, 476))
    d.transition("closed", "fin")
    d.transition("draft", "cancelled", label="cancela", at=(96, 228), label_anchor="end")

    d.note(54, 410, 420, [
        "CANCELLED también desde PENDING_VALIDATION, CONFIRMED,",
        "ALLOCATED, ON_HOLD y BACKORDER: libera reservas y cupo.",
        "Si ya hay factura, cancelar exige nota crédito.",
    ])
    return d


# ---------------------------------------------------------------------------
# SM-03 · Subscription
# ---------------------------------------------------------------------------
@builder(
    "sm-03",
    "No se activa sin entitlement reconciliado con el fabricante ni se cancela fuera de la ventana contractual; la suspensión se levanta al regularizar el pago y un aprovisionamiento que agota reintentos termina en PROVISIONING_FAILED, no en un limbo.",
    "Estados",
    "Subscription — suscripción",
)
def sm_03():
    d = Diagram(
        980,
        384,
        "SM-03 · Subscription — ciclo de vida de una suscripción cloud",
        "Maquina de estados UML de Subscription: DRAFT, PROVISIONING, PROVISIONING_FAILED, ACTIVE, PAST_DUE, SUSPENDED, CANCELLED y EXPIRED",
    )
    d.initial("init", 30, 106)
    d.state("draft", 54, 84, 92, 44, "DRAFT")
    d.state("provisioning", 190, 84, 140, 44, "PROVISIONING")
    d.state("active", 372, 84, 104, 44, "ACTIVE")
    d.state("pastdue", 520, 84, 108, 44, "PAST_DUE")
    d.state("suspended", 686, 84, 118, 44, "SUSPENDED")
    d.state("failed", 170, 220, 190, 44, "PROVISIONING_FAILED")
    d.state("expired", 410, 220, 124, 44, "EXPIRED")
    d.state("cancelled", 640, 220, 140, 44, "CANCELLED")
    d.final("fin1", 559, 242)
    d.final("fin2", 804, 242)

    d.transition("init", "draft")
    d.transition("draft", "provisioning", label="envía", at=(168, 98))
    d.transition("provisioning", "active", label="activa", at=(351, 98))
    d.transition("active", "pastdue", label="impago", at=(498, 98))
    d.transition("pastdue", "suspended", label="suspende", at=(657, 98))
    d.transition("suspended", "active", via=[(745, 50), (424, 50)], label="regulariza pago", at=(585, 40))
    d.transition("provisioning", "failed", label="agota reintentos", at=(274, 176), label_anchor="start")
    d.transition("failed", "provisioning", dashed=True, label="reintenta", at=(330, 196), label_anchor="start")
    d.transition("failed", "cancelled", via=[(265, 292), (710, 292)], label="cancela y revierte",
                 at=(488, 282))
    d.transition("suspended", "cancelled", label="cancela (en ventana)", at=(754, 176), label_anchor="start")
    d.transition("active", "expired", label="fin de término", at=(432, 178), label_anchor="end")
    d.transition("expired", "fin1")
    d.transition("cancelled", "fin2")

    d.note(54, 302, 310, [
        "Activar exige entitlement reconciliado.",
        "Cancelar solo en la ventana válida.",
        "PROVISIONING_FAILED tras 5 intentos:",
        "se reintenta o se cancela con reverso.",
    ])
    return d


# ---------------------------------------------------------------------------
# SM-04 · Renewal
# ---------------------------------------------------------------------------
@builder(
    "sm-04",
    "La renovación es idempotente por periodo: no se completa sin pago o crédito aprobado y no puede ejecutarse dos veces para el mismo dueDate.",
    "Estados",
    "Renewal — renovación",
)
def sm_04():
    d = Diagram(
        980,
        284,
        "SM-04 · Renewal — estados de una renovación",
        "Maquina de estados UML de Renewal: SCHEDULED, QUOTED, PENDING_PAYMENT, RENEWED, FAILED y LAPSED",
    )
    d.initial("init", 38, 106)
    d.state("scheduled", 62, 84, 160, 44, "SCHEDULED")
    d.state("quoted", 282, 84, 132, 44, "QUOTED")
    d.state("pending", 472, 84, 204, 44, "PENDING_PAYMENT")
    d.state("renewed", 744, 84, 140, 44, "RENEWED")
    d.state("failed", 472, 210, 150, 44, "FAILED")
    d.state("lapsed", 664, 210, 130, 44, "LAPSED")
    d.final("finR", 928, 106)
    d.final("finL", 820, 232)

    d.transition("init", "scheduled")
    d.transition("scheduled", "quoted", label="cotiza", at=(252, 98))
    d.transition("quoted", "pending", label="acepta", at=(443, 98))
    d.transition("pending", "renewed", label="paga", at=(710, 98))
    d.transition("pending", "failed", label="rechazo", at=(548, 178), label_anchor="start")
    d.transition("failed", "pending", dashed=True, label="reintento", at=(610, 190), label_anchor="start")
    d.transition("pending", "lapsed", label="vence el plazo", at=(702, 174), label_anchor="start")
    d.transition("renewed", "finR")
    d.transition("lapsed", "finL")

    d.note(62, 162, 330, [
        "Renovar exige pago o crédito aprobado.",
        "Una sola renovación por periodo: la clave es dueDate.",
        "LAPSED = venció el periodo sin renovar.",
    ])
    return d


# ---------------------------------------------------------------------------
# SM-05 · Invoice
# ---------------------------------------------------------------------------
@builder(
    "sm-05",
    "La factura emitida es inmutable: se corrige con nota crédito, nunca editando. Sin líneas no se emite y una factura en moneda distinta exige tipo de cambio registrado.",
    "Estados",
    "Invoice — factura",
)
def sm_05():
    d = Diagram(
        980,
        290,
        "SM-05 · Invoice — estados de una factura",
        "Maquina de estados UML de Invoice: DRAFT, ISSUED, PARTIALLY_PAID, PAID, OVERDUE, VOID y CREDITED",
    )
    d.initial("init", 34, 106)
    d.state("draft", 58, 84, 100, 44, "DRAFT")
    d.state("issued", 208, 84, 104, 44, "ISSUED")
    d.state("partial", 362, 84, 164, 44, "PARTIALLY_PAID")
    d.state("paid", 576, 84, 112, 44, "PAID")
    d.state("void", 80, 212, 124, 44, "VOID")
    d.state("credited", 300, 212, 132, 44, "CREDITED")
    d.state("overdue", 560, 212, 136, 44, "OVERDUE")
    d.final("finP", 714, 106)
    d.final("finV", 236, 234)
    d.final("finC", 456, 234)

    d.transition("init", "draft")
    d.transition("draft", "issued", label="emite", at=(183, 98))
    d.transition("issued", "partial", label="pago\nparcial", at=(337, 98))
    d.transition("partial", "paid", label="paga\nresto", at=(551, 98))
    d.transition("draft", "void", label="anula", at=(96, 172), label_anchor="end")
    d.transition("issued", "overdue", label="vence el plazo", at=(450, 194), label_anchor="end")
    d.transition("issued", "credited", label="nota crédito", at=(240, 182), label_anchor="end")
    d.transition("overdue", "paid", label="regulariza", at=(672, 174), label_anchor="start")
    d.transition("paid", "finP")
    d.transition("void", "finV")
    d.transition("credited", "finC")
    return d


# ---------------------------------------------------------------------------
# SM-06 · Shipment
# ---------------------------------------------------------------------------
@builder(
    "sm-06",
    "No se entrega más de lo despachado ni un serial viaja en dos envíos activos. La entrega parcial actualiza la orden, no la cierra, y un RMA exige orden, serial y evidencia.",
    "Estados",
    "Shipment — envío",
)
def sm_06():
    d = Diagram(
        980,
        332,
        "SM-06 · Shipment — estados de un envío",
        "Maquina de estados UML de Shipment: CREATED, PICKING, SHIPPED, IN_TRANSIT, DELIVERED, FAILED, RETURNED y CANCELLED",
    )
    d.initial("init", 34, 106)
    d.state("created", 58, 84, 120, 44, "CREATED")
    d.state("picking", 226, 84, 104, 44, "PICKING")
    d.state("shipped", 378, 84, 110, 44, "SHIPPED")
    d.state("transit", 536, 84, 128, 44, "IN_TRANSIT")
    d.state("delivered", 712, 84, 120, 44, "DELIVERED")
    d.state("cancelled", 58, 212, 128, 44, "CANCELLED")
    d.state("failed", 330, 212, 120, 44, "FAILED")
    d.state("returned", 560, 212, 140, 44, "RETURNED")
    d.final("finD", 858, 106)
    d.final("finR", 726, 234)

    d.transition("init", "created")
    d.transition("created", "picking", label="prepara", at=(202, 98))
    d.transition("picking", "shipped", label="despacha", at=(354, 98))
    d.transition("shipped", "transit", label="en ruta", at=(512, 98))
    d.transition("transit", "delivered", label="entrega", at=(688, 98))
    d.transition("created", "cancelled", label="cancela", at=(98, 172), label_anchor="end")
    d.transition("transit", "failed", label="novedad", at=(474, 174), label_anchor="end")
    d.transition("failed", "shipped", dashed=True, label="reintenta", at=(384, 184), label_anchor="end")
    d.transition("delivered", "returned", label="RMA", at=(640, 172), label_anchor="end")
    d.transition("delivered", "finD")
    d.transition("returned", "finR")

    d.note(58, 270, 540, [
        "Un serial no viaja en dos envíos activos; no se entrega más de lo despachado.",
        "La entrega parcial actualiza la orden; no la cierra.",
    ])
    return d


# ---------------------------------------------------------------------------
# SM-07 · StockReservation
# ---------------------------------------------------------------------------
@builder(
    "sm-07",
    "Una reserva nunca supera el ATP del nodo. Si expira se libera con evento y no puede confirmarse; confirmar y liberar son terminales para esa reserva.",
    "Estados",
    "StockReservation — reserva de stock",
)
def sm_07():
    d = Diagram(
        980,
        272,
        "SM-07 · StockReservation — estados de una reserva de stock",
        "Maquina de estados UML de StockReservation: HELD, CONFIRMED, RELEASED y EXPIRED",
    )
    d.initial("init", 32, 154)
    d.state("held", 60, 132, 120, 44, "HELD")
    d.state("confirmed", 340, 56, 140, 44, "CONFIRMED")
    d.state("released", 340, 132, 130, 44, "RELEASED")
    d.state("expired", 340, 208, 130, 44, "EXPIRED")
    d.final("finC", 520, 78)
    d.final("finR", 520, 154)
    d.final("finE", 520, 230)

    d.transition("init", "held")
    d.transition("held", "confirmed", label="confirma orden", at=(200, 98), label_anchor="start")
    d.transition("held", "released", label="libera (cancela orden)", at=(260, 146))
    d.transition("held", "expired", label="vence (expiresAt)", at=(188, 214), label_anchor="start")
    d.transition("confirmed", "finC")
    d.transition("released", "finR")
    d.transition("expired", "finE")

    d.note(600, 112, 360, [
        "Una reserva no puede superar el ATP.",
        "Confirmar una reserva expirada se rechaza.",
        "Reservar de más también.",
    ])
    return d


# ---------------------------------------------------------------------------
# SD-01 · Cotizar 50 portatiles
# ---------------------------------------------------------------------------
@builder(
    "sd-01",
    "El precio y la disponibilidad se calculan una sola vez y se congelan en la versión v1: la cotización no reserva stock ni cupo de crédito. Un precio vencido o un cambio de condiciones obliga a versionar, no a editar.",
    "Secuencias",
    "Cotizar 50 portátiles",
)
def sd_01():
    sd = SequenceDiagram(
        980,
        "SD-01 · Cotizar 50 portátiles — precio explicable, vigencia y aprobación",
        "Diagrama de secuencia: el reseller solicita cotizacion, Sales consulta Pricing e Inventory, versiona y envia a aprobacion",
    )
    sd.participant("u", 78, "Comprador", "reseller autorizado")
    sd.participant("api", 230, "API /api/v1", "QuoteController")
    sd.participant("sales", 420, "Sales", "Quote · versiones")
    sd.participant("pricing", 590, "Pricing", "motor de precio")
    sd.participant("inv", 745, "Inventory", "ATP y reservas")
    sd.participant("appr", 900, "Aprobaciones", "descuento")

    sd.message("u", "api", "POST /quotes {sku, 50 uds, término 12}")
    sd.message("api", "sales", "createQuote(partnerId, líneas, vigencia)")
    sd.message("sales", "pricing", "calculate(partner, sku, 50, 12)")
    sd.message("pricing", "pricing", "resuelve contrato + lista vigente + reglas")
    sd.message("pricing", "sales", "PriceCalculation + breakdown", dashed=True)
    sd.message("sales", "inv", "checkAvailability(sku, 50 uds)")
    sd.message("inv", "sales", "ATP 120 · leadTime 5 d · observedAt", dashed=True)
    sd.message("sales", "sales", "versiona v1: congela cálculo y snapshot")
    sd.message("sales", "appr", "requestDiscount(quoteVersionId, 12 %)")
    sd.message("appr", "sales", "aprueba (gerente): aprobación registrada", dashed=True)
    sd.message("sales", "api", "Quote v1 · SENT · validUntil", dashed=True)
    sd.message("api", "u", "201 Created {quoteId, version 1}", dashed=True)
    return sd


# ---------------------------------------------------------------------------
# SD-02 · Convertir cotizacion en orden (idempotente + outbox)
# ---------------------------------------------------------------------------
@builder(
    "sd-02",
    "La orden, la reserva y el evento de outbox se escriben en una sola transacción: o pasa todo o no pasa nada. El relay publica al menos una vez; el consumidor ERP deduplica por messageId y los fallos van a DLQ con reintento.",
    "Secuencias",
    "Convertir cotización en orden",
)
def sd_02():
    sd = SequenceDiagram(
        980,
        "SD-02 · Convertir cotización en orden — idempotencia, crédito, reserva y outbox",
        "Diagrama de secuencia: POST /orders idempotente, validacion de credito, reserva de inventario y publicacion del evento por outbox hacia ERP",
    )
    sd.participant("u", 66, "Comprador")
    sd.participant("api", 190, "API /api/v1", "OrderController")
    sd.participant("order", 330, "Ordering", "SalesOrder")
    sd.participant("credit", 466, "Crédito", "partner · cupo")
    sd.participant("inv", 590, "Inventory", "reservas")
    sd.participant("db", 716, "PostgreSQL", "orden + outbox (1 tx)")
    sd.participant("erp", 868, "Relay outbox", "→ Kafka → ERP")

    sd.message("u", "api", "POST /orders {quoteVersionId, poNumber} + Idempotency-Key")
    sd.message("api", "order", "placeOrder(quoteVersionId, key)")
    sd.message("order", "credit", "checkCredit(partnerId, total)")
    sd.message("credit", "order", "cupo disponible: 120.000 USD", dashed=True)
    sd.message("order", "inv", "reserve(sku, 50, orderId)")
    sd.message("inv", "order", "reservationId · HELD · expiresAt", dashed=True)
    sd.message("order", "order", "SalesOrder CONFIRMED + líneas + historial")
    sd.message("order", "db", "INSERT orden + reserva + outbox")
    sd.message("db", "order", "COMMIT", dashed=True)
    sd.message("order", "api", "201 {orderId, status: CONFIRMED}", dashed=True)
    sd.message("api", "u", "orden confirmada (reintento seguro)", dashed=True)
    sd.message("erp", "db", "poll outbox pendiente")
    sd.message("db", "erp", "OrderConfirmed + eventId", dashed=True)
    sd.message("erp", "db", "publica en Kafka y marca publishedAt", dashed=True)
    return sd


# ---------------------------------------------------------------------------
# SD-03 · Aprovisionar 100 asientos cloud
# ---------------------------------------------------------------------------
@builder(
    "sd-03",
    "La suscripción solo pasa a ACTIVE cuando existe un entitlement emitido por el fabricante. Si el fabricante falla, Integration reintenta hasta 5 veces con backoff; al agotar los intentos la suscripción pasa a PROVISIONING_FAILED, se emite ProvisioningFailed, se alerta a Operations y no se factura. El alta nunca se confirma con un entitlement inventado.",
    "Secuencias",
    "Aprovisionar 100 asientos cloud",
)
def sd_03():
    sd = SequenceDiagram(
        980,
        "SD-03 · Aprovisionar 100 asientos cloud — entitlement antes de activar",
        "Diagrama de secuencia: creacion de la suscripcion, aprovisionamiento en el fabricante, activacion con entitlement y emision del cargo; al agotar 5 reintentos la suscripcion pasa a PROVISIONING_FAILED sin cargo",
    )
    sd.participant("u", 68, "Comprador")
    sd.participant("api", 200, "API /api/v1", "suscripciones")
    sd.participant("sub", 360, "Subscriptions", "ciclo de vida")
    sd.participant("integ", 530, "Integration", "adaptador fabricante")
    sd.participant("mfr", 700, "Fabricante", "portal / API")
    sd.participant("bill", 868, "Billing", "factura · cargos")

    sd.message("u", "api", "POST /subscriptions {sku, 100 asientos, 12 m}")
    sd.message("api", "sub", "create(orderId, sku, 100, 12)")
    sd.message("sub", "sub", "Subscription PROVISIONING")
    sd.message("sub", "integ", "provision(sku, seats=100, term=12)")
    sd.message("integ", "mfr", "POST /entitlements (idempotente)")
    sd.message("mfr", "integ", "entitlementId · renewAt", dashed=True)
    sd.message("integ", "sub", "Entitlement(manufacturerEntitlementId, seats)", dashed=True)
    sd.message("sub", "sub", "ACTIVE + outbox SubscriptionActivated")
    sd.message("sub", "bill", "emite cargo del término")
    sd.message("bill", "sub", "Invoice: DRAFT → ISSUED", dashed=True)
    sd.message("sub", "api", "201 Subscription ACTIVE", dashed=True)
    sd.message("api", "u", "201 {subscriptionId, entitlementId}", dashed=True)
    return sd


# ---------------------------------------------------------------------------
# SD-04 · Cambio de asiento con prorrateo
# ---------------------------------------------------------------------------
@builder(
    "sd-04",
    "Cada alta o baja de asientos tiene fecha efectiva y un monto proporcional calculado por Billing con el período restante. El entitlement del fabricante se actualiza y reconcilia; la cantidad de asientos nunca queda negativa.",
    "Secuencias",
    "Cambio de asiento con prorrateo",
)
def sd_04():
    sd = SequenceDiagram(
        980,
        "SD-04 · Cambio de asiento con prorrateo — SKUs de suscripción",
        "Diagrama de secuencia: SeatChange con delta, prorrateo, actualizacion del entitlement en el fabricante y cargo proporcional",
    )
    sd.participant("u", 68, "Comprador")
    sd.participant("api", 204, "API /api/v1", "suscripciones")
    sd.participant("sub", 360, "Subscriptions", "asientos · término")
    sd.participant("bill", 532, "Billing", "prorrateo")
    sd.participant("integ", 690, "Integration", "adaptador fabricante")
    sd.participant("mfr", 860, "Fabricante", "portal / API")

    sd.message("u", "api", "POST /subscriptions/{id}/seats {delta: +20}")
    sd.message("api", "sub", "changeSeats(+20, effectiveDate)")
    sd.message("sub", "sub", "SeatChange: delta, quantityAfter, prorrateo")
    sd.message("sub", "bill", "prorate(12 días restantes / 365)")
    sd.message("bill", "sub", "prorationAmount: Money", dashed=True)
    sd.message("sub", "integ", "updateEntitlement(seats=120)")
    sd.message("integ", "mfr", "PATCH /entitlements/{id} {seats: 120}")
    sd.message("mfr", "integ", "ok · seats 120", dashed=True)
    sd.message("integ", "sub", "entitlement reconciliado", dashed=True)
    sd.message("sub", "api", "SeatChange APPLIED + prorationAmount", dashed=True)
    sd.message("api", "u", "120 asientos · cobro proporcional", dashed=True)
    return sd


# ---------------------------------------------------------------------------
# SD-05 · Renovacion de suscripcion
# ---------------------------------------------------------------------------
@builder(
    "sd-05",
    "La renovación se dispara por fecha (T-60) y es idempotente por dueDate. Sin cupo o pago aprobado no pasa de PENDING_PAYMENT; cuando se completa, extiende el entitlement y deja el nuevo término listo para el siguiente ciclo.",
    "Secuencias",
    "Renovación de suscripción",
)
def sd_05():
    sd = SequenceDiagram(
        980,
        "SD-05 · Renovación — aviso, cotización, crédito, entitlement y factura",
        "Diagrama de secuencia: RenewalDue, cotizacion de renovacion, aceptacion, validacion de credito, extension del entitlement y facturacion",
    )
    sd.participant("u", 74, "Comprador")
    sd.participant("ren", 236, "Renovación", "Renewal · dueDate")
    sd.participant("sub", 410, "Subscription", "término vigente")
    sd.participant("cred", 556, "Crédito", "partner · cupo")
    sd.participant("bill", 706, "Billing", "nuevo término")
    sd.participant("integ", 866, "Integration", "entitlement")

    sd.message("ren", "ren", "RenewalDue (T-60 días): crea Renewal SCHEDULED")
    sd.message("ren", "sub", "congela asientos, término y precio vigente")
    sd.message("sub", "ren", "ACTIVE · 100 asientos · 12 m", dashed=True)
    sd.message("ren", "u", "cotización de renovación (QUOTED)")
    sd.message("u", "ren", "POST /renewals/{id}/accept")
    sd.message("ren", "cred", "checkCredit(partnerId, importe)")
    sd.message("cred", "ren", "cupo OK → PENDING_PAYMENT", dashed=True)
    sd.message("ren", "ren", "RenewalCompleted (idempotente por dueDate)")
    sd.message("ren", "bill", "emite factura del nuevo término")
    sd.message("ren", "integ", "extendEntitlement(subscriptionId, 12 meses)")
    sd.message("integ", "ren", "entitlement extendido · nueva fecha", dashed=True)
    sd.message("ren", "u", "RENEWED · próxima renovación en 12 meses", dashed=True)
    return sd


# ---------------------------------------------------------------------------
# SD-06 · Copiloto de IA con tool calling y HITL
# ---------------------------------------------------------------------------
@builder(
    "sd-06",
    "El LLM propone la llamada; el copiloto la ejecuta con el token del usuario y contra el dominio. No escribe: draft_quote devuelve un borrador que el reseller debe confirmar (HITL) y cada tool deja traza para auditoría y evaluación.",
    "Secuencias",
    "Copiloto de IA con tool calling",
)
def sd_06():
    sd = SequenceDiagram(
        980,
        "SD-06 · Copiloto de IA — tool calling con identidad del usuario y HITL",
        "Diagrama de secuencia: el reseller pregunta al copiloto, el LLM pide tools, el copiloto las ejecuta contra marketplace-core con el token del usuario y devuelve una respuesta con fuentes",
    )
    sd.participant("u", 74, "Reseller", "usuario autenticado")
    sd.participant("cop", 238, "Copiloto", "FastAPI · orquestador")
    sd.participant("llm", 406, "LLM", "planifica · tool calling")
    sd.participant("tools", 580, "Tools / MCP", "precio · stock · borrador")
    sd.participant("core", 790, "marketplace-core", "API /api/v1")

    sd.message("u", "cop", "“¿Precio y stock de 50 portátiles?”")
    sd.message("cop", "llm", "prompt + tools del rol + tenantId")
    sd.message("llm", "cop", "tool_call: get_partner_price(sku, 50, 12)")
    sd.message("cop", "tools", "invoke con token del usuario (no el del LLM)")
    sd.message("tools", "core", "POST /pricing/calculate")
    sd.message("core", "tools", "finalPrice · breakdown · validUntil", dashed=True)
    sd.message("tools", "cop", "PriceCalculation explicable", dashed=True)
    sd.message("cop", "llm", "tool_result")
    sd.message("llm", "cop", "tool_call: check_availability(sku, 50)")
    sd.message("cop", "tools", "invoke")
    sd.message("tools", "core", "GET /inventory/availability")
    sd.message("core", "tools", "ATP · leadTime · observedAt", dashed=True)
    sd.message("tools", "cop", "disponibilidad con timestamp", dashed=True)
    sd.message("cop", "llm", "tool_result")
    sd.message("llm", "cop", "respuesta: precio, stock, vigencia, alternativas")
    sd.message("cop", "u", "respuesta con fuentes + borrador a confirmar", dashed=True)
    return sd

from pathlib import Path
import html
import re
import unicodedata

import markdown


ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
SCRIPTS = ROOT / "scripts"


def make_slugify(prefix):
    def slugify(value, separator):
        value = unicodedata.normalize("NFKD", value)
        value = value.encode("ascii", "ignore").decode("ascii")
        value = re.sub(r"[^\w\s-]", "", value.lower())
        value = re.sub(r"[-\s]+", separator, value).strip(separator)
        if not value:
            value = "seccion"
        return prefix + value

    return slugify


def sequence_card(label, title, steps, note=None):
    items = []
    for index, (source, target, message) in enumerate(steps, start=1):
        route = (
            f"<strong>{html.escape(source)}</strong>"
            '<span class="arrow" aria-hidden="true">→</span>'
            f"<strong>{html.escape(target)}</strong>"
        )
        items.append(
            f'<li><span class="seq-step">{index:02d}</span>'
            f'<div><p class="seq-route">{route}</p>'
            f"<p>{html.escape(message)}</p></div></li>"
        )

    note_html = ""
    if note:
        note_html = f'<p class="seq-note">{html.escape(note)}</p>'

    return (
        '<figure class="sequence-card">'
        f'<figcaption><span class="fig-label">{html.escape(label)}</span>'
        f"{html.escape(title)}</figcaption>"
        f'<ol class="sequence-list">{"".join(items)}</ol>'
        f"{note_html}</figure>"
    )


VALUE_CHAIN_HTML = """
<figure class="value-chain-figure" aria-label="Cadena de valor de Nexsys">
  <div class="value-chain">
    <div class="chain-node">
      <strong>Fabricantes</strong>
      <span>portafolio y reglas</span>
    </div>
    <div class="chain-arrow" aria-hidden="true">→</div>
    <div class="chain-node focal">
      <strong>Nexsys</strong>
      <span>mayorista VAD</span>
    </div>
    <div class="chain-arrow" aria-hidden="true">→</div>
    <div class="chain-node">
      <strong>Resellers</strong>
      <span>VAR · ISV · SI</span>
    </div>
    <div class="chain-arrow" aria-hidden="true">→</div>
    <div class="chain-node">
      <strong>Cliente final</strong>
      <span>empresa o entidad</span>
    </div>
  </div>
  <div class="systems-band">
    <strong>Sistemas que ya existen: el marketplace integra, no reemplaza</strong>
    <span>ERP / facturación · CRM · Progress (a confirmar) · logística · identidad</span>
  </div>
  <figcaption class="chain-caption">El reseller es el cliente; el cliente final es contexto de licenciamiento y uso.</figcaption>
</figure>
""".strip()


HARDWARE_FLOW_HTML = sequence_card(
    "Flujo 1",
    "Hardware: 50 portátiles",
    [
        ("Reseller", "Marketplace", "Busca laptop 16 GB / 512 GB SSD."),
        ("Marketplace", "Pricing / Inventory", "Consulta catálogo, precio del partner y ATP."),
        ("Pricing / Inventory", "Marketplace", "Precio, moneda, vigencia, disponibilidad y fuente."),
        ("Marketplace", "Reseller", "Resultados y alternativas."),
        ("Reseller", "Marketplace", "Solicita cotización por 50 unidades."),
        ("Marketplace", "Marketplace", "Versiona la cotización y aplica descuentos y aprobaciones."),
        ("Marketplace", "Reseller", "Cotización con vigencia."),
        ("Reseller", "Marketplace", "Emite la orden de compra."),
        ("Marketplace", "ERP", "Valida crédito y crea la orden de venta."),
        ("ERP", "Fabricante", "Orden de compra / solicitud de stock o drop-ship."),
        ("Fabricante", "Logística", "Despacho."),
        ("Logística", "ERP", "Tracking, seriales y POD."),
        ("ERP", "Marketplace", "Estado y factura."),
        ("Marketplace", "Reseller", "Estado de la orden y factura."),
    ],
    note="Un fallo en logística o ERP no puede perder la orden: outbox, reintentos y reconciliación.",
)


CLOUD_FLOW_HTML = sequence_card(
    "Flujo 2",
    "Cloud: 100 asientos",
    [
        ("Reseller", "Marketplace", "Ordena 100 asientos, término 12 meses."),
        ("Marketplace", "Crédito / Facturación", "Valida línea de crédito y condiciones."),
        ("Marketplace", "Suscripción / Entitlement", "Crea la suscripción."),
        ("Suscripción / Entitlement", "Portal / API del fabricante", "Aprovisiona o activa licencias."),
        ("Portal / API del fabricante", "Suscripción / Entitlement", "Entitlement ID, estado y fecha de renovación."),
        ("Suscripción / Entitlement", "Marketplace", "Suscripción activa."),
        ("Marketplace", "Reseller", "Confirmación y acceso."),
        ("Crédito / Facturación", "Reseller", "Factura mensual o anual según contrato."),
        ("Portal / API del fabricante", "Suscripción / Entitlement", "Reporte de consumo y reconciliación."),
        ("Suscripción / Entitlement", "Crédito / Facturación", "Ajustes, prorrateo, renovación o cancelación."),
    ],
    note="Durante el término hay altas, bajas, cambios de asiento, prorrateo y renovación.",
)


def build_toc(tokens, max_level=3, skip_ids=None):
    items = []
    if skip_ids is None:
        skip_ids = set()

    for token in tokens:
        level = token["level"]

        if token["id"] in skip_ids:
            continue

        if level < 2:
            items.append(build_toc(token["children"], max_level, skip_ids))
            continue

        if level > max_level:
            continue

        label = html.escape(token["name"], quote=True)
        children = build_toc(token["children"], max_level, skip_ids)
        sublist = ""
        if children:
            sublist = f'<ul class="toc-sub">{children}</ul>'

        items.append(
            f'<li><a href="#{token["id"]}">{label}</a>{sublist}</li>'
        )

    return "".join(items)


def convert_document(path, prefix, mermaid_blocks, skip_ids=None, text=None):
    if text is None:
        text = path.read_text(encoding="utf-8")

    md = markdown.Markdown(
        extensions=[
            "tables",
            "fenced_code",
            "sane_lists",
            "toc",
            "attr_list",
        ],
        extension_configs={
            "toc": {
                "slugify": make_slugify(prefix),
                "permalink": False,
            }
        },
    )

    body = md.convert(text)

    block_iterator = iter(mermaid_blocks)

    def replace_mermaid(match):
        try:
            return next(block_iterator)
        except StopIteration:
            return f'<pre class="mermaid-fallback">{match.group(1)}</pre>'

    body = re.sub(
        r'<pre><code class="language-mermaid">(.*?)</code></pre>',
        replace_mermaid,
        body,
        flags=re.S,
    )

    body = re.sub(
        r"<table>(.*?)</table>",
        r'<div class="table-wrap"><table>\1</table></div>',
        body,
        flags=re.S,
    )

    if skip_ids is None:
        skip_ids = {
            "plan-cargo-senior-forward-deployed-engineer",
            "plan-entrevista-presencial-lunes-28-de-diciembre-de-2026-830-a-m",
            "modelo-base-para-disenar-el-marketplace-b2b-de-nexsys",
            "dominio-agregados-datos-apis-y-fases-para-cubrir-los-24-modulos",
        }
    toc_items = build_toc(md.toc_tokens, skip_ids=skip_ids)
    toc = f'<ul class="toc-list">{toc_items}</ul>' if toc_items else ""
    return body, toc


def main():
    plan_html, plan_toc = convert_document(
        DOCS / "00_plan_maestro.md",
        "plan-",
        [],
    )

    model_html, model_toc = convert_document(
        DOCS / "01_modelo_negocio.md",
        "modelo-",
        [VALUE_CHAIN_HTML, HARDWARE_FLOW_HTML, CLOUD_FLOW_HTML],
    )

    domain_html, domain_toc = convert_document(
        DOCS / "02_modelo_dominio_completo.md",
        "dominio-",
        [],
    )

    css = (SCRIPTS / "docs.css").read_text(encoding="utf-8")
    js = (SCRIPTS / "docs.js").read_text(encoding="utf-8")
    template = (SCRIPTS / "index_template.html").read_text(encoding="utf-8")

    output = (
        template.replace("__CSS__", css)
        .replace("__JS__", js)
        .replace("__PLAN_TOC__", plan_toc)
        .replace("__MODELO_TOC__", model_toc)
        .replace("__DOMINIO_TOC__", domain_toc)
        .replace("__PLAN_HTML__", plan_html)
        .replace("__MODELO_HTML__", model_html)
        .replace("__DOMINIO_HTML__", domain_html)
    )

    destination = DOCS / "index.html"
    destination.write_text(output, encoding="utf-8")

    print(f"Generado: {destination}")
    print(f"Plan: {len(plan_html):,} caracteres de HTML")
    print(f"Módulo 1: {len(model_html):,} caracteres de HTML")
    print(f"Módulo 2: {len(domain_html):,} caracteres de HTML")
    print(f"Total: {len(output):,} caracteres")

    build_architecture(css, js)
    build_uml(css, js)
    build_robustez(css, js)
    build_plan_impl(css, js)
    build_extra_docs(css, js)
    build_progress(css, js)
    import build_data_dictionary
    build_data_dictionary.build()


def build_architecture(css, js):
    arch_html, arch_toc = convert_document(
        DOCS / "03_analisis_y_arquitectura.md",
        "arq-",
        [],
        skip_ids=set(),
    )

    template = (SCRIPTS / "arch_template.html").read_text(encoding="utf-8")

    output = (
        template.replace("__CSS__", css)
        .replace("__JS__", js)
        .replace("__ARCH_TOC__", arch_toc)
        .replace("__ARCH_HTML__", arch_html)
    )

    destination = DOCS / "03_analisis_y_arquitectura.html"
    destination.write_text(output, encoding="utf-8")

    print(f"Generado: {destination}")
    print(f"Módulo 3: {len(arch_html):,} caracteres de HTML")
    print(f"Total módulo 3: {len(output):,} caracteres")


def build_uml(css, js):
    import uml_diagrams

    figures = uml_diagrams.build_all()
    for key, item in figures.items():
        for issue in item["issues"]:
            print(f"  aviso UML {key}: {issue}")

    source = (DOCS / "04_diagramas_uml.md").read_text(encoding="utf-8")
    text = source
    for key, item in figures.items():
        token = f"@@UML({key})@@"
        text = text.replace(f"<p>{token}</p>", item["html"]).replace(token, item["html"])

    missing = re.findall(r"<p>@@UML\(([a-z0-9-]+)\)@@</p>", text)
    if missing:
        raise SystemExit(f"Placeholders UML sin resolver: {missing}")

    uml_html, uml_toc = convert_document(
        DOCS / "04_diagramas_uml.md",
        "uml-",
        [],
        skip_ids=set(),
        text=text,
    )

    template = (SCRIPTS / "uml_template.html").read_text(encoding="utf-8")
    output = (
        template.replace("__CSS__", css)
        .replace("__JS__", js)
        .replace("__UML_TOC__", uml_toc)
        .replace("__UML_HTML__", uml_html)
    )

    destination = DOCS / "04_diagramas_uml.html"
    destination.write_text(output, encoding="utf-8")

    print(f"Generado: {destination}")
    print(f"Módulo 4: {len(uml_html):,} caracteres de HTML")
    print(f"Total módulo 4: {len(output):,} caracteres")


def build_robustez(css, js):
    rob_html, rob_toc = convert_document(
        DOCS / "05_robustez.md",
        "rob-",
        [],
        skip_ids=set(),
    )

    template = (SCRIPTS / "robustez_template.html").read_text(encoding="utf-8")
    output = (
        template.replace("__CSS__", css)
        .replace("__JS__", js)
        .replace("__ROB_TOC__", rob_toc)
        .replace("__ROB_HTML__", rob_html)
    )

    destination = DOCS / "05_robustez.html"
    destination.write_text(output, encoding="utf-8")

    print(f"Generado: {destination}")
    print(f"Módulo 5: {len(rob_html):,} caracteres de HTML")
    print(f"Total módulo 5: {len(output):,} caracteres")


def build_plan_impl(css, js):
    impl_html, impl_toc = convert_document(
        DOCS / "06_plan_implementacion_detallado.md",
        "impl-",
        [],
        skip_ids=set(),
    )

    template = (SCRIPTS / "plan_template.html").read_text(encoding="utf-8")
    output = (
        template.replace("__CSS__", css)
        .replace("__JS__", js)
        .replace("__IMPL_TOC__", impl_toc)
        .replace("__IMPL_HTML__", impl_html)
    )

    destination = DOCS / "06_plan_implementacion_detallado.html"
    destination.write_text(output, encoding="utf-8")

    print(f"Generado: {destination}")
    print(f"Módulo 6: {len(impl_html):,} caracteres de HTML")
    print(f"Total módulo 6: {len(output):,} caracteres")


EXTRA_DOCS = [
    {
        "src": "07_plan_90_dias.md",
        "out": "07_plan_90_dias.html",
        "prefix": "d90-",
        "anchor": "plan-90-dias",
        "short": "Plan de 90 días",
        "title": "Nexsys · Plan de los primeros 90 días",
        "desc": "Plan de los primeros 90 días para el rol de Senior Forward Deployed Engineer en Nexsys: diagnóstico, cuatro tramos con gates verificables, métricas de negocio y orden de sacrificio.",
        "kicker": "Documento aparte · Diagnóstico · Cuatro tramos · 90 días",
        "h1": 'Plan de los primeros <span class="cover-accent">90 días</span>',
        "lead": "Del día 1 al 90: diagnóstico, cuatro tramos con gates verificables, métricas de negocio y un orden de sacrificio explícito si la capacidad no alcanza.",
        "note": "<strong>Fuente editable:</strong> <code>docs/07_plan_90_dias.md</code> · Entrevista presencial: lunes 28 de diciembre de 2026, 8:30 a. m.",
        "pills": [
            "4 tramos · 13 semanas",
            "192 S · 160 backend + 32 portal",
            "Hitos día 30 · 60 · 90",
            "SLO de 05 §9.1",
        ],
        "prev": "06_plan_implementacion_detallado.html",
        "next": "08_ai_copilot_y_mcp.html",
        "footer_left": "Documento de preparación · Nexsys de Colombia · 24 de diciembre de 2026",
    },
    {
        "src": "08_ai_copilot_y_mcp.md",
        "out": "08_ai_copilot_y_mcp.html",
        "prefix": "ai-",
        "anchor": "ai-copilot",
        "short": "AI Sales Copilot y MCP",
        "title": "Nexsys · AI Sales Copilot, tools y MCP",
        "desc": "Diseño del AI Sales Copilot del Marketplace B2B: arquitectura FastAPI, catálogo de 11 tools, servidor MCP, RAG con citas, human-in-the-loop y evaluación con golden set.",
        "kicker": "Documento aparte · IA con gobierno · Tools · RAG · Evaluación",
        "h1": 'AI Sales Copilot, <span class="cover-accent">tools y MCP</span>',
        "lead": "Un copiloto que recomienda y prepara borradores de cotización sin inventar precios, stock ni estados: tools de solo lectura, RAG con citas, human-in-the-loop y evaluación bloqueante.",
        "note": "<strong>Fuente editable:</strong> <code>docs/08_ai_copilot_y_mcp.md</code> · Entrevista presencial: lunes 28 de diciembre de 2026, 8:30 a. m.",
        "pills": [
            "11 tools · 6 llamadas por turno",
            "draft_quote sin persistencia",
            "Golden set ≥ 60 casos",
            "Gates 98 / 100 / 95 / 0",
        ],
        "prev": "07_plan_90_dias.html",
        "next": "09_integraciones_y_progress.html",
        "footer_left": "Documento de preparación · Nexsys de Colombia · 24 de diciembre de 2026",
    },
    {
        "src": "09_integraciones_y_progress.md",
        "out": "09_integraciones_y_progress.html",
        "prefix": "intg-",
        "anchor": "integraciones",
        "short": "Integraciones y Progress",
        "title": "Nexsys · Integraciones ERP, CRM, fabricantes y Progress",
        "desc": "Diseño de integraciones del Marketplace B2B: contrato de eventos, outbox, inbox, DLQ, ERP, CRM, fabricantes y los patrones de integración con Progress/OpenEdge como hipótesis.",
        "kicker": "Documento aparte · ERP · CRM · Fabricantes · Progress",
        "h1": 'Integraciones ERP, CRM, fabricantes y <span class="cover-accent">Progress</span>',
        "lead": "Cómo conectar el marketplace con lo que ya existe sin acoplarse ni duplicar la verdad: eventos versionados, outbox transaccional, DLQ con replay, reconciliación programada y una capa anti-corrupción para el legado.",
        "note": "<strong>Fuente editable:</strong> <code>docs/09_integraciones_y_progress.md</code> · Progress/OpenEdge es hipótesis a confirmar (`03` §2.5).",
        "pills": [
            "Outbox + inbox + DLQ",
            "At-least-once con efecto único",
            "WF-40…43 · E12",
            "Progress: hipótesis a confirmar",
        ],
        "prev": "08_ai_copilot_y_mcp.html",
        "next": "10_story_bank.html",
        "footer_left": "Documento de preparación · Nexsys de Colombia · 24 de diciembre de 2026",
    },
    {
        "src": "10_story_bank.md",
        "out": "10_story_bank.html",
        "prefix": "sb-",
        "anchor": "story-bank",
        "short": "Story bank y posicionamiento",
        "title": "Nexsys · Story bank y posicionamiento",
        "desc": "Story bank para la entrevista de Senior Forward Deployed Engineer: brief de posicionamiento de 2 minutos, seis historias STAR verificables, preguntas de descubrimiento y guía de ensayo.",
        "kicker": "Documento aparte · M0 y M7 · Historias STAR · Descubrimiento",
        "h1": 'Story bank y <span class="cover-accent">posicionamiento</span>',
        "lead": "Seis historias verificables, un guion de dos minutos y ocho preguntas de descubrimiento. Cada afirmación se puede mostrar en el repositorio; lo que no está documentado se deja como plantilla y no se inventa.",
        "note": "<strong>Fuente editable:</strong> <code>docs/10_story_bank.md</code> · Entrevista presencial: lunes 28 de diciembre de 2026, 8:30 a. m.",
        "pills": [
            "6 historias STAR",
            "Brief de 2 minutos",
            "8 preguntas de descubrimiento",
            "Regla de honestidad",
        ],
        "prev": "09_integraciones_y_progress.html",
        "next": "11_frontend_portal.html",
        "footer_left": "Documento de preparación · Nexsys de Colombia · 24 de diciembre de 2026",
    },
    {
        "src": "11_frontend_portal.md",
        "out": "11_frontend_portal.html",
        "prefix": "fe-",
        "anchor": "frontend-portal",
        "short": "Portal del reseller (frontend)",
        "title": "Nexsys · Portal del reseller (frontend)",
        "desc": "Track de frontend del Marketplace B2B: portal del reseller en Next.js y TypeScript, 8 paquetes FE, 32 sesiones, BFF-lite, OIDC PKCE, reglas de UX y gate G9.",
        "kicker": "Documento aparte · Track FE · Portal del reseller · 8 paquetes · 32 S",
        "h1": 'Portal del reseller: <span class="cover-accent">frontend</span>',
        "lead": "Ocho paquetes, 32 sesiones y un gate (G9) para que el marketplace se use desde una interfaz: login, catálogo, precio explicable, carrito, cotización con aprobación de descuento, orden y factura.",
        "note": "<strong>Fuente editable:</strong> <code>docs/11_frontend_portal.md</code> · Primer corte: portal del reseller (la consola de operaciones y el copiloto en UI quedan fuera).",
        "pills": [
            "8 paquetes FE · 32 S",
            "Next.js + TypeScript",
            "Cookie httpOnly · OIDC PKCE",
            "Gate G9 · Playwright + axe",
        ],
        "prev": "10_story_bank.html",
        "next": "progreso_implementacion.html",
        "footer_left": "Documento de preparación · Nexsys de Colombia · 25 de diciembre de 2026",
    },
]


def build_extra_docs(css, js):
    template = (SCRIPTS / "doc_template.html").read_text(encoding="utf-8")
    for meta in EXTRA_DOCS:
        body_html, body_toc = convert_document(
            DOCS / meta["src"],
            meta["prefix"],
            [],
            skip_ids=set(),
        )
        pills = "".join(f'<span class="pill">{html.escape(p)}</span>' for p in meta["pills"])
        footer_links = (
            '<a href="index.html">index.html</a> · '
            '<a href="03_analisis_y_arquitectura.html">Arquitectura</a> · '
            '<a href="04_diagramas_uml.html">Diagramas UML</a> · '
            '<a href="05_robustez.html">Diseño robusto</a> · '
            '<a href="06_plan_implementacion_detallado.html">Plan detallado</a>'
        )
        output = (
            template.replace("__DESC__", html.escape(meta["desc"], quote=True))
            .replace("__TITLE__", html.escape(meta["title"]))
            .replace("__BRAND_KICKER__", html.escape(meta["kicker"]))
            .replace("__BRAND_TITLE__", html.escape(meta["title"]))
            .replace("__NAV_PREV__", meta["prev"])
            .replace("__NAV_NEXT__", meta["next"])
            .replace("__KICKER__", html.escape(meta["kicker"]))
            .replace("__H1__", meta["h1"])
            .replace("__LEAD__", meta["lead"])
            .replace("__NOTE__", meta["note"])
            .replace("__PILLS__", pills)
            .replace("__SHORT_TITLE__", html.escape(meta["short"]))
            .replace("__ANCHOR__", meta["anchor"])
            .replace("__TOC__", body_toc)
            .replace("__BODY__", body_html)
            .replace("__FOOTER_LEFT__", meta["footer_left"])
            .replace("__SOURCE__", meta["src"])
            .replace("__FOOTER_LINKS__", footer_links)
            .replace("__CSS__", css)
            .replace("__JS__", js)
        )
        destination = DOCS / meta["out"]
        destination.write_text(output, encoding="utf-8")
        print(f"Generado: {destination}")
        print(f"  {len(body_html):,} caracteres de HTML")


PROGRESS_CSS = """
<style>
  .prog-dashboard { margin: 0 0 2rem; }
  .prog-kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 0.75rem; margin: 0 0 1.25rem; }
  .prog-kpi { background: var(--surface); border: 1px solid var(--line); border-radius: 14px; padding: 0.9rem 1rem; }
  .prog-kpi span { display: block; color: var(--muted); font-size: 0.76rem; letter-spacing: 0.06em; text-transform: uppercase; }
  .prog-kpi strong { display: block; font-size: 1.65rem; line-height: 1.2; margin: 0.2rem 0; color: var(--ink); }
  .prog-kpi small { color: var(--muted); font-size: 0.8rem; }
  .prog-stages { display: grid; gap: 0.55rem; }
  .prog-stage { background: var(--surface); border: 1px solid var(--line); border-radius: 12px; padding: 0.6rem 0.85rem; }
  .prog-stage-head { display: flex; flex-wrap: wrap; gap: 0.5rem; justify-content: space-between; font-size: 0.88rem; color: var(--ink); }
  .prog-stage-head b { font-weight: 650; }
  .prog-stage-head span { color: var(--muted); }
  .prog-bar { height: 8px; border-radius: 99px; background: var(--accent-soft); overflow: hidden; margin-top: 0.45rem; }
  .prog-bar i { display: block; height: 100%; background: var(--accent); border-radius: 99px; }
  .prog-bar.done i { background: var(--gold); }
  .prog-caption { color: var(--muted); font-size: 0.82rem; margin: 0.5rem 0 1.1rem; }
</style>
"""


def build_progress(css, js):
    source = ROOT / "PROGRESO.md"
    text = source.read_text(encoding="utf-8")
    body_html, body_toc = convert_document(source, "prog-", [], skip_ids=set(), text=text)
    template = (SCRIPTS / "doc_template.html").read_text(encoding="utf-8")

    kpis = []
    for line in text.splitlines():
        m = re.match(
            r"^\|\s*(Sesiones cerradas|Paquetes cerrados|Etapas cerradas|Gates verdes|Track FE \(portal\))\s*\|\s*([^|]+?)\s*\|\s*\*\*(.+?)\*\*\s*\|",
            line,
        )
        if m:
            kpis.append((m.group(1), m.group(2).strip(), m.group(3).strip()))

    stages = []
    for line in text.splitlines():
        m = re.match(
            r"^\|\s*(\d+)\s*\|\s*(E\d+)\s*\|\s*([^|]+?)\s*\|\s*([^|]+?)\s*\|\s*(\d+)\s*\|\s*(\d+)\s*\|\s*([\d,]+) %\s*\|\s*([^|]+?)\s*\|\s*(.+?)\s*\|$",
            line,
        )
        if m:
            stages.append(
                {
                    "num": m.group(1),
                    "stage": m.group(2),
                    "name": m.group(3),
                    "packages": m.group(4),
                    "total": int(m.group(5)),
                    "closed": int(m.group(6)),
                    "pct": m.group(7),
                    "gate": m.group(8),
                    "status": m.group(9).replace("**", "").replace("`", ""),
                }
            )

    kpi_html = "".join(
        f'<div class="prog-kpi"><span>{html.escape(name)}</span><strong>{html.escape(pct)}</strong>'
        f"<small>{html.escape(value)}</small></div>"
        for name, value, pct in kpis
    )
    bars = []
    for s in stages:
        pct_num = (s["closed"] / s["total"] * 100) if s["total"] else 0
        done = " done" if pct_num >= 100 else ""
        bars.append(
            '<div class="prog-stage">'
            '<div class="prog-stage-head">'
            f'<b>{html.escape(s["stage"])} · {html.escape(s["name"])}</b>'
            f'<span>{s["closed"]}/{s["total"]} S · {html.escape(s["pct"])} % · {html.escape(s["gate"])} · {html.escape(s["status"])}</span>'
            "</div>"
            f'<div class="prog-bar{done}"><i style="width:{pct_num:.1f}%"></i></div>'
            "</div>"
        )

    dashboard = (
        PROGRESS_CSS
        + '<section class="prog-dashboard" aria-label="Tablero de avance">'
        + f'<div class="prog-kpis">{kpi_html}</div>'
        + '<div class="prog-stages">'
        + "".join(bars)
        + "</div>"
        + '<p class="prog-caption">Barras por etapa (S cerradas / S de la etapa). El detalle, el checklist de los 51 WF y los 8 FE y la bitácora están abajo; el archivo editable es <code>PROGRESO.md</code>.</p>'
        + "</section>"
    )

    pills = "".join(
        f'<span class="pill">{html.escape(p)}</span>'
        for p in [
            "17/192 S · 8,9 %",
            "6/59 paq. · 10,2 %",
            "E1 cerrada · G0",
            "WF-30 en curso",
        ]
    )
    meta = {
        "desc": "Tablero de avance de la implementación del Marketplace B2B de Nexsys: porcentaje por sesiones, paquetes, etapas y gates, con el checklist de los 51 WF y los 8 FE.",
        "title": "Nexsys · Progreso de implementación",
        "kicker": "Seguimiento · % de avance · 14 etapas · 51 WF + 8 FE",
        "h1": 'Progreso de <span class="cover-accent">implementación</span>',
        "lead": "Avance por fases del plan de 14 etapas y 51 paquetes: porcentaje por sesiones, paquetes, etapas y gates, checklist por etapa y bitácora de cada bloque cerrado.",
        "note": "<strong>Fuente editable:</strong> <code>PROGRESO.md</code> (raíz del repo) · Se regenera con <code>python scripts\\build_docs.py</code> · Actualizado al 25-dic-2026.",
        "pills": pills,
        "prev": "11_frontend_portal.html",
        "next": "index.html",
        "short": "Progreso de implementación",
        "anchor": "progreso",
        "footer_left": "Seguimiento interno · Marketplace B2B Nexsys · 25 de diciembre de 2026",
    }
    footer_links = (
        '<a href="index.html">index.html</a> · '
        '<a href="06_plan_implementacion_detallado.html">Plan detallado</a> · '
        '<a href="07_plan_90_dias.html">Plan de 90 días</a>'
    )
    output = (
        template.replace("__DESC__", html.escape(meta["desc"], quote=True))
        .replace("__TITLE__", html.escape(meta["title"]))
        .replace("__BRAND_KICKER__", html.escape(meta["kicker"]))
        .replace("__BRAND_TITLE__", html.escape(meta["title"]))
        .replace("__NAV_PREV__", meta["prev"])
        .replace("__NAV_NEXT__", meta["next"])
        .replace("__KICKER__", html.escape(meta["kicker"]))
        .replace("__H1__", meta["h1"])
        .replace("__LEAD__", meta["lead"])
        .replace("__NOTE__", meta["note"])
        .replace("__PILLS__", pills)
        .replace("__SHORT_TITLE__", html.escape(meta["short"]))
        .replace("__ANCHOR__", meta["anchor"])
        .replace("__TOC__", body_toc)
        .replace("__BODY__", dashboard + body_html)
        .replace("__FOOTER_LEFT__", meta["footer_left"])
        .replace("__SOURCE__", "PROGRESO.md")
        .replace("__FOOTER_LINKS__", footer_links)
        .replace("__CSS__", css)
        .replace("__JS__", js)
    )
    destination = DOCS / "progreso_implementacion.html"
    destination.write_text(output, encoding="utf-8")
    print(f"Generado: {destination}")
    print(f"  {len(output):,} caracteres de HTML")


if __name__ == "__main__":
    main()

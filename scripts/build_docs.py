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


if __name__ == "__main__":
    main()

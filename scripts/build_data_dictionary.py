"""Genera docs/diccionario_datos.html a partir de docs/02_modelo_dominio_completo.md.

Uso: python scripts/build_data_dictionary.py
No duplica el modelo: lo extrae de 02 (§3 contextos, §4 agregados/entidades,
§6 tablas) para que el diccionario no pueda divergir del documento fuente.
"""
from __future__ import annotations

import html
import json
import re
from pathlib import Path

import dd_entities
import dd_fields

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
SCRIPTS = ROOT / "scripts"
SOURCE = DOCS / "02_modelo_dominio_completo.md"
OUTPUT = DOCS / "diccionario_datos.html"

DOMAIN_META = {
    "1": {"slug": "tenant-acceso", "context": "Platform / Identity", "stage": "E1–E4", "modules": "1, 23"},
    "2": {"slug": "red-comercial", "context": "Network", "stage": "E2", "modules": "2, 3, 19"},
    "3": {"slug": "contratos", "context": "Network", "stage": "E2", "modules": "8"},
    "4": {"slug": "catalogo", "context": "Catalog", "stage": "E3", "modules": "4, 5"},
    "5": {"slug": "pricing", "context": "Pricing", "stage": "E5", "modules": "6, 7"},
    "6": {"slug": "inventario", "context": "Inventory", "stage": "E6", "modules": "9, 10"},
    "7": {"slug": "carrito-cotizaciones", "context": "Sales", "stage": "E7", "modules": "11, 12"},
    "8": {"slug": "ordenes", "context": "Ordering", "stage": "E8", "modules": "13, 14"},
    "9": {"slug": "facturacion", "context": "Billing", "stage": "E9", "modules": "15"},
    "10": {"slug": "suscripciones", "context": "Subscriptions", "stage": "E10", "modules": "16, 17"},
    "11": {"slug": "logistica", "context": "Logistics", "stage": "E11", "modules": "18"},
    "12": {"slug": "integraciones", "context": "Integration", "stage": "E12 (base en E1/E8)", "modules": "20, 21, 22"},
    "13": {"slug": "seguridad-auditoria", "context": "Platform / Audit", "stage": "E4 (auditoría WF-14)", "modules": "23, 24"},
}

GLOBAL_REFERENCE = {
    "tenant", "manufacturer", "manufacturer_program", "certification",
    "currency_config", "fx_rate", "tax_rate",
}


def md_inline(text: str) -> str:
    """Escapa HTML y convierte `code` y **bold** sin tocar el resto."""
    out = html.escape(text, quote=False)
    out = re.sub(r"`([^`]+)`", r"<code>\1</code>", out)
    out = re.sub(r"\*\*([^*]+)\*\*", r"<strong>\1</strong>", out)
    return out


def snake(name: str) -> str:
    s1 = re.sub(r"(.)([A-Z][a-z]+)", r"\1_\2", name)
    s2 = re.sub(r"([a-z0-9])([A-Z])", r"\1_\2", s1)
    return s2.lower()


def parse_section(text: str) -> dict:
    sec = text[text.index("## 3. Mapa de contextos"):text.index("## 4. Agregados")]
    modules = []
    for line in sec.splitlines():
        m = re.match(r"^\|\s*(\d+)\s*\|\s*([^|]+?)\s*\|\s*([^|]+?)\s*\|\s*(\d)\s*\|\s*`([^`]+)`\s*\|", line)
        if m:
            modules.append({
                "id": int(m.group(1)), "name": m.group(2).strip(),
                "context": m.group(3).strip(), "phase": int(m.group(4)),
                "root": m.group(5).strip(),
            })
    return {"modules": modules}


def parse_entities(text: str) -> list:
    body = text[text.index("## 4. Agregados"):text.index("## 5. Relaciones")]
    parts = re.split(r"\n### 4\.(\d+) ", body)
    domains = []
    for k in range(1, len(parts), 2):
        num, chunk = parts[k], parts[k + 1]
        lines = chunk.splitlines()
        title = lines[0].strip()
        meta = DOMAIN_META[num]
        aggregates, entities, invariants = [], [], []
        states, events = "", []
        mode = "entities"
        group = ""
        for raw in lines[1:]:
            line = raw.strip()
            if not line:
                continue
            if line.startswith("#### "):
                group = line[5:].strip()
                mode = "entities"
                continue
            if line.startswith("**Agregado:**"):
                aggregates.extend(re.findall(r"`([^`]+)`", line))
                mode = "entities"
                continue
            if line.startswith("**Invariantes:**"):
                mode = "invariants"
                continue
            if line.startswith("**Estados:**"):
                states = line.split(":**", 1)[1].strip()
                mode = "none"
                continue
            if line.startswith("**Eventos:**"):
                tail = line.split(":**", 1)[1].strip()
                head = tail.split(". ", 1)[0]
                head = re.sub(r"\([^)]*\)", "", head)
                events.extend(re.findall(r"`([^`]+)`", head))
                mode = "none"
                continue
            if line.startswith("**") and line.endswith(":**"):
                mode = "none"
                continue
            if not line.startswith("- "):
                continue
            item = line[2:].strip()
            if mode == "invariants":
                invariants.append(item)
                continue
            if mode != "entities":
                continue
            for segment in re.split(r";\s*(?=`[A-Za-z])", item):
                segment = segment.strip().rstrip(".")
                m = re.match(r"^((?:`[^`]+`(?:\s*,\s*)?)+)(?::\s*(.*))?$", segment, re.S)
                if not m:
                    continue
                names = re.findall(r"`([^`]+)`", m.group(1))
                rest = (m.group(2) or "").strip()
                if len(names) > 1 and not m.group(2):
                    for nm in names:
                        entities.append({"name": nm, "fields": [], "description": "", "group": group})
                    continue
                name = names[0]
                fields, description = [], rest
                if rest.startswith("`"):
                    split = re.split(r"\.\s+", rest, maxsplit=1)
                    head = split[0]
                    description = split[1] if len(split) > 1 else ""
                    for f in re.findall(r"`([^`]+)`", head):
                        if f not in fields:
                            fields.append(f)
                    head = re.sub(r"`[^`]+`", "", head)
                    head = re.sub(r"\([^)]*\)", "", head)
                    leftover = re.sub(r"[\s,;.]", "", head)
                    if leftover:
                        description = (split[0] + " " + description).strip() if leftover else description
                        if not description:
                            description = split[0]
                entities.append({"name": name, "fields": fields, "description": description, "group": group})
        domains.append({
            "num": f"4.{num}", "title": title, "slug": meta["slug"],
            "context": meta["context"], "stage": meta["stage"], "modules": meta["modules"],
            "aggregates": sorted(set(aggregates)), "entities": entities,
            "invariants": invariants, "states": states, "events": events,
        })
    return domains


def parse_tables(text: str) -> list:
    body = text[text.index("## 6. Tablas núcleo"):text.index("## 7. Áreas de estado")]
    rows = []
    for line in body.splitlines():
        if not line.startswith("| `"):
            continue
        cells = [c.strip() for c in line.strip().strip("|").split("|")]
        if len(cells) < 4:
            continue
        names = re.findall(r"`([^`]+)`", cells[0])
        columns = re.findall(r"`([^`]+)`", cells[1])
        for nm in names:
            rows.append({
                "name": nm, "columns": columns,
                "constraints": cells[2], "notes": cells[3],
                "reference": nm in GLOBAL_REFERENCE,
            })
    return rows


def build() -> None:
    text = SOURCE.read_text(encoding="utf-8")
    model = parse_section(text)
    domains = parse_entities(text)
    tables = parse_tables(text)

    roots = {m["root"]: m for m in model["modules"]}

    table_names = {t["name"] for t in tables}

    for d in domains:
        for e in d["entities"]:
            e["root"] = e["name"] in roots
            tname = snake(e["name"])
            e["table"] = tname if tname in table_names else ""
            e["definition"] = dd_entities.ENTITY_DEFS.get(e["name"], "")

    for t in tables:
        specs = []
        for col in t["columns"]:
            spec = dd_fields.TABLE_FIELDS.get(t["name"], {}).get(col) or dd_fields.BASE_FIELDS.get(col)
            if not spec:
                raise SystemExit(f"Falta especificacion del campo {t['name']}.{col}")
            specs.append({"name": col, "description": spec[0], "kind": spec[1], "lov": spec[2]})
        t["fields"] = specs

    data = {"domains": domains, "tables": tables, "modules": model["modules"]}
    stats = {
        "domains": len(domains),
        "entities": sum(len(d["entities"]) for d in domains),
        "aggregates": sum(1 for d in domains for e in d["entities"] if e["root"]),
        "tables": len(tables),
        "events": len({ev for d in domains for ev in d["events"]}),
        "invariants": sum(len(d["invariants"]) for d in domains),
        "modules": len(model["modules"]),
        "fields": sum(len(t["fields"]) for t in tables),
    }

    css = (SCRIPTS / "docs.css").read_text(encoding="utf-8")
    js = (SCRIPTS / "docs.js").read_text(encoding="utf-8")

    data_json = json.dumps(data, ensure_ascii=False).replace("</", "<\\/")

    page = TEMPLATE.replace("__CSS__", css).replace("__JS__", js).replace("__DATA__", data_json)
    page = page.replace("__STATS__", json.dumps(stats, ensure_ascii=False))
    OUTPUT.write_text(page, encoding="utf-8")
    print(f"Generado: {OUTPUT}")
    print("  " + ", ".join(f"{k}={v}" for k, v in stats.items()))


TEMPLATE = r"""<!doctype html>
<html lang="es">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="description" content="Diccionario de datos y catálogo de entidades del Marketplace B2B de Nexsys: agregados, entidades, campos, invariantes, estados y tablas, extraído del modelo de dominio 02.">
  <meta name="color-scheme" content="light dark">
  <title>Nexsys · Diccionario de datos y catálogo de entidades</title>
  <link rel="icon" href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64'%3E%3Crect width='64' height='64' rx='14' fill='%230e5a63'/%3E%3Cpath d='M18 45V19h7l14 17V19h7v26h-7L25 28v17z' fill='white'/%3E%3C/svg%3E">
  <script>
    (function () {
      try {
        var saved = localStorage.getItem("nexsys-docs-theme");
        var prefersDark = window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
        document.documentElement.dataset.theme = saved || (prefersDark ? "dark" : "light");
      } catch (error) {
        document.documentElement.dataset.theme = "light";
      }
    })();
  </script>
  <style>
__CSS__
  </style>
  <style>
    .dd-wrap { width: min(1640px, calc(100% - 20px)); margin: 0 auto; }
    .topbar-inner { max-width: none !important; padding-left: 14px !important; padding-right: 14px !important; padding-top: 8px !important; padding-bottom: 8px !important; }
    .dd-hero { padding: 20px 0 8px; }
    .dd-hero h1 { font-family: var(--font-display); font-size: clamp(1.65rem, 3.2vw, 2.45rem); line-height: 1.05; margin: 6px 0 8px; color: var(--ink); letter-spacing: -0.01em; }
    .dd-hero h1 span { color: var(--accent); }
    .dd-hero p.lead { max-width: 1100px; color: var(--muted); font-size: 0.95rem; line-height: 1.48; margin: 4px 0; }
    .dd-hero .source { color: var(--muted); font-size: 0.86rem; margin-top: 10px; }
    .dd-stats { display: grid; grid-template-columns: repeat(auto-fit, minmax(122px, 1fr)); gap: 8px; margin-top: 12px; }
    .dd-stat { background: var(--surface); border: 1px solid var(--line); border-radius: 12px; padding: 8px 12px; }
    .dd-stat b { display: block; font-size: 1.32rem; color: var(--ink); line-height: 1.1; }
    .dd-stat span { color: var(--muted); font-size: 0.78rem; text-transform: uppercase; letter-spacing: 0.06em; }
    .dd-controls { position: sticky; top: 0; z-index: 20; background: color-mix(in srgb, var(--bg) 90%, transparent); backdrop-filter: blur(10px); border-top: 1px solid var(--line); border-bottom: 1px solid var(--line); padding: 7px 0; margin: 8px 0 12px; }
    .dd-controls-inner { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; }
    .dd-search { flex: 1 1 280px; min-width: 220px; }
    .dd-search input { width: 100%; padding: 10px 12px; border-radius: 10px; border: 1px solid var(--line-strong); background: var(--surface); color: var(--ink); font: inherit; }
    .dd-search input:focus { outline: 2px solid var(--accent); outline-offset: 1px; }
    .dd-tabs { display: inline-flex; border: 1px solid var(--line-strong); border-radius: 10px; overflow: hidden; background: var(--surface); }
    .dd-tabs button { border: 0; background: transparent; padding: 9px 14px; font: inherit; color: var(--muted); cursor: pointer; }
    .dd-tabs button[aria-selected="true"] { background: var(--accent); color: var(--on-accent); }
    .dd-chips { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; }
    .dd-chip { border: 1px solid var(--line-strong); background: var(--surface); color: var(--muted); border-radius: 999px; padding: 5px 10px; font-size: 0.78rem; cursor: pointer; }
    .dd-chip[aria-pressed="true"] { border-color: var(--accent); color: var(--accent); background: var(--accent-soft); font-weight: 600; }
    .dd-count { color: var(--muted); font-size: 0.85rem; margin-left: auto; }
    .dd-domain { margin: 0 0 22px; scroll-margin-top: 78px; }
    .dd-domain-head { display: flex; flex-wrap: wrap; align-items: baseline; gap: 6px 10px; padding-bottom: 6px; border-bottom: 2px solid var(--line); margin-bottom: 10px; }
    .dd-domain h2 { font-family: var(--font-display); font-size: 1.28rem; margin: 0; color: var(--ink); }
    .dd-domain .num { font-family: var(--font-mono); color: var(--muted); font-size: 0.85rem; }
    .dd-tag { display: inline-flex; align-items: center; border-radius: 999px; padding: 2px 9px; font-size: 0.74rem; border: 1px solid var(--line); background: var(--surface-2); color: var(--muted); white-space: nowrap; }
    .dd-tag.ctx { border-color: var(--accent); color: var(--accent); background: var(--accent-soft); }
    .dd-tag.root { border-color: var(--gold); color: var(--gold); background: var(--gold-soft); }
    .dd-ent-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(330px, 1fr)); gap: 9px; }
    .dd-ent { background: var(--surface); border: 1px solid var(--line); border-radius: 12px; padding: 11px 13px; }
    .dd-ent h3 { margin: 0 0 4px; font-size: 1rem; color: var(--ink); display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
    .dd-ent h3 code { background: transparent; color: var(--ink); padding: 0; font-size: 1rem; font-weight: 700; }
    .dd-fields { display: flex; flex-wrap: wrap; gap: 5px; margin: 8px 0 4px; }
    .dd-field { font-family: var(--font-mono); font-size: 0.76rem; padding: 2px 7px; border-radius: 6px; border: 1px solid var(--line); background: var(--surface-2); color: var(--ink); }
    .dd-desc { color: var(--muted); font-size: 0.8rem; margin: 5px 0 0; line-height: 1.42; }
    .dd-def { color: var(--ink); font-size: 0.86rem; line-height: 1.5; margin: 7px 0 2px; }
    .dd-kind { display: inline-block; padding: 1px 8px; border-radius: 999px; font-size: 0.72rem; font-weight: 700; border: 1px solid var(--line-strong); white-space: nowrap; }
    .dd-kind.open { color: var(--accent); border-color: var(--accent); background: var(--accent-soft); }
    .dd-kind.closed { color: var(--gold); border-color: var(--gold); background: var(--gold-soft); }
    .dd-lov { color: var(--muted); font-size: 0.8rem; min-width: 170px; }
    .dd-tblock { margin: 0 0 16px; }
    .dd-thead { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 4px; }
    .dd-thead h3 { margin: 0; font-size: 1rem; }
    .dd-thead h3 code { background: transparent; padding: 0; font-size: 1rem; font-weight: 700; color: var(--ink); }
    .dd-tnote { color: var(--muted); font-size: 0.8rem; margin: 0 0 6px; }
    .dd-fields-table { min-width: 760px; }
    .dd-fields-table td:first-child { white-space: nowrap; }
    .dd-fields-table th:nth-child(3), .dd-fields-table td:nth-child(3) { width: 92px; }
    .dd-fields-table th:nth-child(4), .dd-fields-table td:nth-child(4) { width: 230px; }
    .dd-desc code, .dd-inv code, .dd-states code { font-size: 0.82em; }
    .dd-sub { margin: 12px 0 4px; font-size: 0.8rem; text-transform: uppercase; letter-spacing: 0.06em; color: var(--muted); font-weight: 700; }
    .dd-inv { margin: 6px 0 0; padding-left: 18px; color: var(--ink); font-size: 0.87rem; }
    .dd-inv li { margin: 4px 0; }
    .dd-meta { display: flex; flex-wrap: wrap; gap: 8px; margin: 4px 0 10px; }
    .dd-panel[hidden] { display: none; }
    .dd-table-wrap { overflow-x: auto; border: 1px solid var(--line); border-radius: 14px; background: var(--surface); }
    table.dd-table { width: 100%; border-collapse: collapse; font-size: 0.85rem; min-width: 900px; }
    table.dd-table th { text-align: left; padding: 10px 12px; background: var(--surface-2); color: var(--muted); font-size: 0.76rem; text-transform: uppercase; letter-spacing: 0.06em; border-bottom: 1px solid var(--line); position: sticky; top: 0; }
    table.dd-table td { padding: 10px 12px; border-bottom: 1px solid var(--line); vertical-align: top; color: var(--ink); }
    table.dd-table tr:last-child td { border-bottom: 0; }
    table.dd-table td:first-child { white-space: nowrap; font-family: var(--font-mono); font-weight: 600; }
    table.dd-table code { font-size: 0.8em; }
    .dd-cols { display: flex; flex-wrap: wrap; gap: 4px; }
    .dd-cols span { font-family: var(--font-mono); font-size: 0.73rem; padding: 1px 6px; border-radius: 5px; background: var(--surface-2); border: 1px solid var(--line); }
    .dd-empty { color: var(--muted); padding: 26px 4px; font-style: italic; }
    .dd-note { background: var(--surface-2); border: 1px solid var(--line); border-left: 4px solid var(--accent); border-radius: 10px; padding: 10px 14px; color: var(--muted); font-size: 0.86rem; margin: 0 0 22px; }
    .dd-footer { color: var(--muted); font-size: 0.84rem; padding: 26px 0 60px; border-top: 1px solid var(--line); margin-top: 30px; }
    @media print {
      .dd-controls, .topbar, .progress { display: none !important; }
      .dd-ent-grid { grid-template-columns: 1fr 1fr; }
      .dd-domain { break-inside: avoid; }
    }
  </style>
</head>
<body>
  <div class="progress" id="progress" aria-hidden="true"></div>

  <header class="topbar">
    <div class="topbar-inner">
      <div class="brand" aria-label="Preparación Nexsys">
        <span class="brand-mark" aria-hidden="true">N</span>
        <span class="brand-copy">
          <span class="brand-kicker">Catálogo de datos · Modelo 02 · Esquema 06</span>
          <span class="brand-title">Diccionario de datos — Marketplace B2B</span>
        </span>
      </div>
      <div class="actions">
        <a class="btn" href="index.html">← Documento principal</a>
        <a class="btn" href="index.html#modulo-2">Modelo 02</a>
        <button class="btn" id="themeToggle" type="button" aria-label="Cambiar tema">Tema oscuro</button>
        <button class="btn primary" id="printButton" type="button">Imprimir / PDF</button>
      </div>
    </div>
  </header>

  <main>
    <section class="dd-wrap dd-hero" aria-labelledby="dd-title">
      <span class="eyebrow">Diccionario de datos · 13 dominios · 24 módulos · 17 propiedades de robustez</span>
      <h1 id="dd-title">Diccionario de datos y <span>catálogo de entidades</span></h1>
      <p class="lead">Agregados, entidades, campos, invariantes, estados y eventos del modelo de dominio, con su correspondencia a tablas, restricciones e índices del esquema. Se extrae automáticamente de <code>02_modelo_dominio_completo.md</code> (§3, §4 y §6); no cambia nada del diseño.</p>
      <p class="source">Fuentes: <code>docs/02_modelo_dominio_completo.md</code> · <code>docs/04_diagramas_uml.md</code> (CD y SM) · <code>docs/06_plan_implementacion_detallado.md</code> (migraciones V1–V18) · <code>docs/05_robustez.md</code> (P-01…P-17). Generado por <code>python scripts\build_data_dictionary.py</code>.</p>
      <div class="dd-stats" id="stats" aria-label="Resumen"></div>
    </section>

    <section class="dd-wrap" aria-label="Filtros">
      <div class="dd-controls">
        <div class="dd-controls-inner dd-wrap">
          <div class="dd-tabs" role="tablist" aria-label="Vista">
            <button type="button" role="tab" id="tabEntities" aria-selected="true" aria-controls="entitiesView">Entidades</button>
            <button type="button" role="tab" id="tabTables" aria-selected="false" aria-controls="tablesView">Tablas</button>
          </div>
          <div class="dd-search">
            <label for="ddFilter" class="sr-only" style="position:absolute;left:-9999px">Buscar</label>
            <input id="ddFilter" type="search" placeholder="Buscar entidad, campo, tabla, restricción o evento…" autocomplete="off">
          </div>
          <div class="dd-chips" id="contextChips" aria-label="Filtrar por contexto"></div>
          <span class="dd-count" id="ddCount"></span>
        </div>
      </div>

      <p class="dd-note"><strong>Convención de esquema (02 §6).</strong> Toda tabla de negocio lleva <code>tenant_id NOT NULL</code>, RLS <code>ENABLE/FORCE</code>, política <code>tenant_isolation</code> y columnas <code>created_at/created_by/updated_at/updated_by</code>; las raíces de agregado llevan <code>version</code>. Los datos de referencia globales (lectura para todos los tenants, escritura de plataforma) son: <code>tenant</code>, <code>manufacturer</code>, <code>manufacturer_program</code>, <code>certification</code>, <code>currency_config</code>, <code>fx_rate</code>, <code>tax_rate</code>. Las FK entre contextos solo apuntan a agregados de referencia estables.</p>

      <p class="dd-note"><strong>Alcance de las tablas.</strong> Las 54 tablas son las «tablas núcleo» de <code>02</code> §6; las entidades de §4 sin tabla listada (p. ej. <code>Category</code>, <code>Bundle</code>, <code>StockMovement</code>, <code>ShipmentLine</code>, <code>Rma</code>, <code>IntegrationEndpoint</code>) se detallan en la migración de su WF en <code>06</code> §5–§8. Cada campo indica <strong>Apertura</strong>: <span class="dd-kind open">Abierto</span> (texto, número, fecha o identificador libre) o <span class="dd-kind closed">Cerrado</span> con su <strong>LOV</strong>. Las LOV de estados salen de <code>02</code> §7 y de los <code>CHECK</code> de las migraciones (V1–V14_1); donde el modelo no fija catálogo se propone el conjunto cerrado coherente. Las definiciones de entidad (≥ 300 caracteres) son la lectura de negocio de <code>01</code>–<code>03</code> para cada entidad. El número de entidades del resumen son fichas de entidad de §4 (una misma entidad puede repetirse si §4 la trata en dos dominios, como <code>AccessPolicy</code>).</p>

      <div class="dd-panel" id="entitiesView" role="tabpanel" aria-labelledby="tabEntities"></div>
      <div class="dd-panel" id="tablesView" role="tabpanel" aria-labelledby="tabTables" hidden></div>
    </section>

    <footer class="dd-wrap dd-footer">
      <p>Diccionario generado desde <code>docs/02_modelo_dominio_completo.md</code> · Marketplace B2B Nexsys de Colombia · 25 de diciembre de 2026. Si cambia el modelo en 02, regenerar con <code>python scripts\build_data_dictionary.py</code>.</p>
    </footer>
  </main>

  <script>
__JS__
  </script>
  <script>
    (function () {
      "use strict";
      var DATA = __DATA__;
      var STATS = __STATS__;

      function esc(s) {
        return String(s == null ? "" : s)
          .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
      }
      function md(s) {
        return esc(s).replace(/`([^`]+)`/g, "<code>$1</code>").replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>");
      }

      var statsEl = document.getElementById("stats");
      var statDefs = [
        ["domains", "dominios"], ["entities", "fichas de entidad"], ["aggregates", "agregados raíz"],
        ["tables", "tablas"], ["fields", "campos documentados"], ["events", "eventos"], ["invariants", "invariantes"], ["modules", "módulos"]
      ];
      statsEl.innerHTML = statDefs.map(function (d) {
        return '<div class="dd-stat"><b>' + esc(STATS[d[0]]) + '</b><span>' + esc(d[1]) + "</span></div>";
      }).join("");

      var ents = DATA.domains;
      var tables = DATA.tables;

      function entityCard(e) {
        var root = e.root ? '<span class="dd-tag root">agregado raíz</span>' : "";
        var table = e.table ? '<span class="dd-tag">tabla: ' + esc(e.table) + "</span>" : "";
        var fields = e.fields && e.fields.length
          ? '<div class="dd-fields">' + e.fields.map(function (f) { return '<span class="dd-field">' + esc(f) + "</span>"; }).join("") + "</div>"
          : "";
        var definition = e.definition ? '<p class="dd-def">' + md(e.definition) + "</p>" : "";
        var note = e.description && e.description !== e.definition ? '<p class="dd-desc"><em>Nota 02 §4:</em> ' + md(e.description) + "</p>" : "";
        var desc = definition + note;
        return '<article class="dd-ent" data-search="' + esc((e.name + " " + (e.fields || []).join(" ") + " " + (e.description || "") + " " + (e.table || "")).toLowerCase()) + '">'
          + "<h3><code>" + esc(e.name) + "</code> " + root + " " + table + "</h3>" + fields + desc + "</article>";
      }

      function domainBlock(d) {
        var events = d.events && d.events.length
          ? '<div class="dd-meta"><span class="dd-tag ctx">eventos</span>' + d.events.map(function (ev) { return '<span class="dd-tag">' + esc(ev) + "</span>"; }).join("") + "</div>"
          : "";
        var states = d.states ? '<div class="dd-meta"><span class="dd-tag ctx">estados</span><span class="dd-desc">' + md(d.states) + "</span></div>" : "";
        var inv = d.invariants && d.invariants.length
          ? '<div class="dd-sub">Invariantes</div><ul class="dd-inv">' + d.invariants.map(function (x) { return "<li>" + md(x) + "</li>"; }).join("") + "</ul>"
          : "";
        var search = (d.title + " " + d.context + " " + d.entities.map(function (e) { return e.name + " " + (e.fields || []).join(" ") + " " + (e.description || ""); }).join(" ") + " " + d.invariants.join(" ") + " " + d.events.join(" ") + " " + d.states).toLowerCase();
        return '<section class="dd-domain" id="' + esc(d.slug) + '" data-context="' + esc(d.context) + '" data-search="' + esc(search) + '">'
          + '<div class="dd-domain-head"><span class="num">' + esc(d.num) + "</span><h2>" + esc(d.title) + '</h2><span class="dd-tag ctx">' + esc(d.context) + "</span>"
          + '<span class="dd-tag">etapa ' + esc(d.stage) + '</span><span class="dd-tag">módulos ' + esc(d.modules) + "</span></div>"
          + events + states
          + '<div class="dd-ent-grid">' + d.entities.map(entityCard).join("") + "</div>"
          + inv + "</section>";
      }

      var entitiesView = document.getElementById("entitiesView");
      entitiesView.innerHTML = ents.map(domainBlock).join("");

      var tablesView = document.getElementById("tablesView");
      tablesView.innerHTML = tables.map(function (t) {
        var meta = (t.name + " " + t.constraints + " " + t.notes).toLowerCase();
        var rows = (t.fields || []).map(function (f) {
          var kindClass = f.kind === "cerrado" ? "closed" : "open";
          var kindLabel = f.kind === "cerrado" ? "Cerrado" : "Abierto";
          var lov = f.lov ? esc(f.lov) : "—";
          var rowSearch = (f.name + " " + f.description + " " + f.lov).toLowerCase();
          return '<tr data-search="' + esc(rowSearch) + '"><td>' + esc(f.name) + "</td><td>" + md(f.description) + '</td><td><span class="dd-kind ' + kindClass + '">' + kindLabel + '</span></td><td class="dd-lov">' + esc(f.lov || "—") + "</td></tr>";
        }).join("");
        var all = (meta + " " + (t.fields || []).map(function (f) { return f.name + " " + f.description + " " + f.lov; }).join(" ")).toLowerCase();
        return '<section class="dd-tblock" data-meta="' + esc(meta) + '" data-search="' + esc(all) + '">'
          + '<div class="dd-thead"><h3><code>' + esc(t.name) + "</code></h3>"
          + (t.reference ? '<span class="dd-tag">referencia global</span>' : "")
          + '<span class="dd-tag">' + (t.fields || []).length + " campos</span></div>"
          + '<p class="dd-tnote">' + (md(t.constraints) || "—") + " · " + (md(t.notes) || "Sin notas") + "</p>"
          + '<div class="dd-table-wrap"><table class="dd-table dd-fields-table"><thead><tr><th>Campo</th><th>Descripción</th><th>Apertura</th><th>LOV</th></tr></thead><tbody>'
          + rows + "</tbody></table></div></section>";
      }).join("");

      var tabs = [document.getElementById("tabEntities"), document.getElementById("tabTables")];
      var filter = document.getElementById("ddFilter");
      var count = document.getElementById("ddCount");
      var chipsEl = document.getElementById("contextChips");
      var state = { view: "entities", context: "", q: "" };

      var contexts = [];
      ents.forEach(function (d) { if (contexts.indexOf(d.context) < 0) contexts.push(d.context); });
      chipsEl.innerHTML = '<button type="button" class="dd-chip" data-ctx="" aria-pressed="true">Todos</button>' +
        contexts.map(function (c) { return '<button type="button" class="dd-chip" data-ctx="' + esc(c) + '" aria-pressed="false">' + esc(c) + "</button>"; }).join("");

      function apply() {
        var q = state.q.trim().toLowerCase();
        if (state.view === "entities") {
          var visible = 0;
          Array.prototype.forEach.call(entitiesView.querySelectorAll(".dd-domain"), function (dom) {
            var okCtx = !state.context || dom.getAttribute("data-context") === state.context;
            var okQ = !q || dom.getAttribute("data-search").indexOf(q) >= 0;
            dom.style.display = (okCtx && okQ) ? "" : "none";
            if (okCtx && okQ) visible++;
          });
          count.textContent = visible + " de " + ents.length + " dominios";
        } else {
          var blocks = 0;
          Array.prototype.forEach.call(tablesView.querySelectorAll(".dd-tblock"), function (blk) {
            var meta = blk.getAttribute("data-meta") || "";
            var all = blk.getAttribute("data-search") || "";
            var ok = !q || all.indexOf(q) >= 0;
            blk.style.display = ok ? "" : "none";
            if (ok) {
              blocks++;
              Array.prototype.forEach.call(blk.querySelectorAll("tbody tr"), function (tr) {
                var show = !q || meta.indexOf(q) >= 0 || tr.getAttribute("data-search").indexOf(q) >= 0;
                tr.style.display = show ? "" : "none";
              });
            }
          });
          count.textContent = blocks + " de " + tables.length + " tablas";
        }
      }

      tabs.forEach(function (tab, i) {
        tab.addEventListener("click", function () {
          state.view = i === 0 ? "entities" : "tables";
          tabs.forEach(function (t, j) { t.setAttribute("aria-selected", j === i ? "true" : "false"); });
          entitiesView.hidden = state.view !== "entities";
          tablesView.hidden = state.view !== "tables";
          chipsEl.style.display = state.view === "entities" ? "" : "none";
          apply();
        });
      });
      chipsEl.addEventListener("click", function (event) {
        var btn = event.target.closest(".dd-chip");
        if (!btn) return;
        state.context = btn.getAttribute("data-ctx") || "";
        Array.prototype.forEach.call(chipsEl.querySelectorAll(".dd-chip"), function (c) {
          c.setAttribute("aria-pressed", c === btn ? "true" : "false");
        });
        apply();
      });
      filter.addEventListener("input", function () { state.q = filter.value; apply(); });
      apply();
    })();
  </script>
</body>
</html>
"""


if __name__ == "__main__":
    build()

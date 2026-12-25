"""Mini kit para dibujar diagramas UML como SVG inline, sin dependencias externas.

Piezas: cajas de clase (con estereotipo y compartimentos), relaciones UML
(asociacion, composicion, agregacion, generalizacion, dependencia), notas,
estados, transiciones y diagramas de secuencia con lineas de vida.

Todo el color sale de las variables CSS del sitio (--surface, --ink, --accent,
--muted, --line, --line-strong) para que funcione en tema claro y oscuro.
"""
from html import escape
import math


def esc(value):
    return escape(str(value), quote=True)


def _f(value):
    text = f"{value:.1f}"
    if text.endswith(".0"):
        text = text[:-2]
    return text


def text_width(label, size, bold=False):
    """Estimacion del ancho de un texto segun el juego de caracteres."""
    label = str(label)
    narrow = sum(1 for ch in label if ch in "ijltfrI.,;:'|!()-/ ")
    wide = sum(1 for ch in label if ch in "mwMW@%")
    units = 0.585 * len(label) - 0.24 * narrow + 0.26 * wide
    if bold:
        units *= 1.07
    return units * size


def _seg_hits_rect(x1, y1, x2, y2, rx, ry, rw, rh, pad=3):
    x0, y0 = rx + pad, ry + pad
    x3, y3 = rx + rw - pad, ry + rh - pad
    if x3 <= x0 or y3 <= y0:
        return False
    dx, dy = x2 - x1, y2 - y1
    t0, t1 = 0.0, 1.0
    for p, q in ((-dx, x1 - x0), (dx, x3 - x1), (-dy, y1 - y0), (dy, y3 - y1)):
        if abs(p) < 1e-9:
            if q < 0:
                return False
            continue
        t = q / p
        if p < 0:
            if t > t1:
                return False
            if t > t0:
                t0 = t
        else:
            if t < t0:
                return False
            if t < t1:
                t1 = t
    return t0 <= t1


class Diagram:
    def __init__(self, width, height, heading, aria):
        self.width = width
        self.height = height
        self.heading = heading
        self.aria = aria
        self.parts = []
        self.boxes = {}
        self.edge_points = []
        self.label_rects = []
        self.issues = []
        self.text(20, 24, heading, size=12.5, fill="var(--muted)", weight="700")

    # ------------------------------------------------------------------ texto
    def text(self, x, y, label, size=10.5, fill="var(--ink)", anchor="start",
             weight=None, style=None):
        attrs = f'x="{_f(x)}" y="{_f(y)}" font-size="{size}" fill="{fill}"'
        if anchor != "start":
            attrs += f' text-anchor="{anchor}"'
        if weight:
            attrs += f' font-weight="{weight}"'
        if style:
            attrs += f' font-style="{style}"'
        self.parts.append(f"<text {attrs}>{esc(label)}</text>")

    def label(self, x, y, label, size=10, fill="var(--muted)", anchor="middle", weight=None):
        self.text(x, y, label, size=size, fill=fill, anchor=anchor, weight=weight)
        w = text_width(label, size, bold=bool(weight))
        x0 = x if anchor == "start" else (x - w if anchor == "end" else x - w / 2)
        self.label_rects.append((x0, y - size, x0 + w, y + 2, str(label)))

    # ------------------------------------------------------------- cajas clase
    def class_box(self, key, x, y, w, name, stereotype=None, attrs=(), kind="entity", pad=10):
        hh = 40 if stereotype else 27
        h = hh + (8 + 15 * len(attrs) if attrs else 0)
        hdr_fill = {"root": "var(--accent-soft)", "entity": "var(--surface-2)", "vo": "var(--surface)"}[kind]
        stroke = "var(--accent)" if kind == "root" else "var(--line-strong)"
        sw = "1.6" if kind == "root" else "1.2"
        dash = ' stroke-dasharray="5 4"' if kind == "vo" else ""

        self.parts.append(
            f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="10" fill="var(--surface)" stroke="none"/>'
        )
        if kind != "vo":
            self.parts.append(
                f'<path d="M {x} {y + 10} A 10 10 0 0 1 {x + 10} {y} H {x + w - 10} '
                f'A 10 10 0 0 1 {x + w} {y + 10} V {y + hh} H {x} Z" fill="{hdr_fill}"/>'
            )
        self.parts.append(
            f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="10" fill="none" '
            f'stroke="{stroke}" stroke-width="{sw}"{dash}/>'
        )
        if attrs:
            self.parts.append(
                f'<line x1="{x}" y1="{y + hh}" x2="{x + w}" y2="{y + hh}" stroke="var(--line)" stroke-width="1"/>'
            )

        if stereotype:
            self.text(x + pad, y + 17, name, size=12.4, weight="700")
            self.text(x + pad, y + 30, stereotype, size=8.6, style="italic",
                      fill="var(--accent)" if kind == "root" else "var(--muted)")
        else:
            self.text(x + pad, y + 18, name, size=12.4, weight="700")

        for index, attr in enumerate(attrs):
            self.text(x + pad, y + hh + 16 + index * 15, attr, size=10.4)

        # comprobacion de desbordamiento de texto
        needed = text_width(name, 12.4, bold=True)
        needed = max(needed, text_width(stereotype or "", 8.6))
        for attr in attrs:
            needed = max(needed, text_width(attr, 10.4))
        if needed + 2 * pad > w:
            self.issues.append(f"{key}: texto necesita {needed + 2 * pad:.0f}px, caja {w}px")

        self.boxes[key] = (x, y, w, h)
        return h

    # ------------------------------------------------------------------- nota
    def note(self, x, y, w, lines, size=9.8):
        h = 14 + len(lines) * 13.5
        fold = 13
        self.parts.append(
            f'<path d="M {x} {y} H {x + w - fold} L {x + w} {y + fold} V {y + h} H {x} Z" '
            f'fill="var(--surface-2)" stroke="var(--line-strong)" stroke-width="1"/>'
        )
        self.parts.append(
            f'<path d="M {x + w - fold} {y} V {y + fold} H {x + w}" fill="none" '
            f'stroke="var(--line-strong)" stroke-width="1"/>'
        )
        for index, line in enumerate(lines):
            self.text(x + 10, y + 17 + index * 13.5, line, size=size, fill="var(--muted)")
        self.boxes[f"note:{x}:{y}"] = (x, y, w, h)

    # --------------------------------------------------------------- anclajes
    def anchor(self, key, side="r", t=0.5):
        x, y, w, h = self.boxes[key]
        if side == "l":
            return (x, y + h * t)
        if side == "r":
            return (x + w, y + h * t)
        if side == "t":
            return (x + w * t, y)
        return (x + w * t, y + h)

    def _center(self, key):
        x, y, w, h = self.boxes[key]
        return (x + w / 2, y + h / 2)

    def _boundary(self, key, toward):
        x, y, w, h = self.boxes[key]
        cx, cy = x + w / 2, y + h / 2
        dx, dy = toward[0] - cx, toward[1] - cy
        if abs(dx) < 1e-6 and abs(dy) < 1e-6:
            return (cx, cy)
        scale = min((w / 2) / abs(dx) if abs(dx) > 1e-9 else 1e9,
                    (h / 2) / abs(dy) if abs(dy) > 1e-9 else 1e9)
        return (cx + dx * scale, cy + dy * scale)

    # ------------------------------------------------------------ relaciones
    def relation(self, a, b, sa="r", sb="l", ta=0.5, tb=0.5, kind="assoc",
                 m_a=None, m_b=None, pos_a=None, pos_b=None, label=None, label_pos=None):
        p1 = self.anchor(a, sa, ta)
        p2 = self.anchor(b, sb, tb)
        dx, dy = p2[0] - p1[0], p2[1] - p1[1]
        length = math.hypot(dx, dy) or 1.0
        ux, uy = dx / length, dy / length
        nx, ny = -uy, ux

        start_trim = 28.0 if kind in ("comp", "agg") else 0.0
        end_trim = 16.0 if kind in ("gen", "real") else 0.0
        ls = (p1[0] + ux * start_trim, p1[1] + uy * start_trim)
        le = (p2[0] - ux * end_trim, p2[1] - uy * end_trim)

        dash = ' stroke-dasharray="6 4"' if kind in ("dep", "real") else ""
        self.parts.append(
            f'<line x1="{_f(ls[0])}" y1="{_f(ls[1])}" x2="{_f(le[0])}" y2="{_f(le[1])}" '
            f'stroke="var(--muted)" stroke-width="1.3"{dash}/>'
        )
        self.edge_points.append(([ls, le], (a, b)))

        def poly(points, fill):
            pts = " ".join(f"{_f(px)},{_f(py)}" for px, py in points)
            self.parts.append(
                f'<polygon points="{pts}" fill="{fill}" stroke="var(--muted)" stroke-width="1.2"/>'
            )

        if kind in ("comp", "agg"):
            c1 = (p1[0] + ux * 14 + nx * 6, p1[1] + uy * 14 + ny * 6)
            c2 = (p1[0] + ux * 28, p1[1] + uy * 28)
            c3 = (p1[0] + ux * 14 - nx * 6, p1[1] + uy * 14 - ny * 6)
            poly([p1, c1, c2, c3], "var(--ink)" if kind == "comp" else "var(--surface)")
        elif kind in ("gen", "real"):
            b1 = (p2[0] - ux * 16 + nx * 7.5, p2[1] - uy * 16 + ny * 7.5)
            b2 = (p2[0] - ux * 16 - nx * 7.5, p2[1] - uy * 16 - ny * 7.5)
            poly([p2, b1, b2], "var(--surface)")
        elif kind == "dep":
            for sign in (1, -1):
                q = (p2[0] - ux * 12 + nx * 5.5 * sign, p2[1] - uy * 12 + ny * 5.5 * sign)
                self.parts.append(
                    f'<line x1="{_f(p2[0])}" y1="{_f(p2[1])}" x2="{_f(q[0])}" y2="{_f(q[1])}" '
                    f'stroke="var(--muted)" stroke-width="1.3"/>'
                )

        horizontal = abs(ux) >= abs(uy)

        def default_pos(point, along, size, side_anchor):
            bx, by = point[0] + ux * along, point[1] + uy * along
            if horizontal:
                return (bx, by - 6), side_anchor
            return (bx + 7, by - 2), "start"

        if m_a:
            if pos_a:
                pa, anch = pos_a, "start"
            else:
                pa, anch = default_pos(p1, start_trim + 12, 10, "start")
            self.label(pa[0], pa[1], m_a, size=9.6, anchor=anch)
        if m_b:
            if pos_b:
                pb, anch = pos_b, "end"
            else:
                pb, anch = default_pos(p2, -(end_trim + 12), 10, "end")
            self.label(pb[0], pb[1], m_b, size=9.6, anchor=anch)

        if label:
            if label_pos:
                lx, ly = label_pos
            else:
                lx, ly = (ls[0] + le[0]) / 2, (ls[1] + le[1]) / 2 - 6
            tw = text_width(label, 9.6) + 10
            self.parts.append(
                f'<rect x="{_f(lx - tw / 2)}" y="{_f(ly - 10)}" width="{_f(tw)}" height="14" '
                f'rx="4" fill="var(--surface)"/>'
            )
            self.label(lx, ly, label, size=9.6, anchor="middle")

    # ------------------------------------------------------- estados / flechas
    def state(self, key, x, y, w, h, name, sub=None):
        self.parts.append(
            f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="18" fill="var(--surface)" '
            f'stroke="var(--line-strong)" stroke-width="1.4"/>'
        )
        cy = y + h / 2
        if sub:
            self.text(x + w / 2, cy - 1, name, size=11.2, weight="700", anchor="middle")
            self.text(x + w / 2, cy + 12, sub, size=8.8, anchor="middle", fill="var(--muted)")
        else:
            self.text(x + w / 2, cy + 4, name, size=11.2, weight="700", anchor="middle")
        self.boxes[key] = (x, y, w, h)

    def initial(self, key, x, y, r=6.5):
        self.parts.append(f'<circle cx="{x}" cy="{y}" r="{r}" fill="var(--ink)"/>')
        self.boxes[key] = (x - r, y - r, 2 * r, 2 * r)

    def final(self, key, x, y, r=9.5):
        self.parts.append(
            f'<circle cx="{x}" cy="{y}" r="{r}" fill="var(--surface)" stroke="var(--ink)" stroke-width="1.6"/>'
        )
        self.parts.append(f'<circle cx="{x}" cy="{y}" r="{r - 4}" fill="var(--ink)"/>')
        self.boxes[key] = (x - r, y - r, 2 * r, 2 * r)

    def arrow(self, points, label=None, at=None, dashed=False, head="filled",
              allow=(), color="var(--muted)", label_anchor="middle", size=9.8):
        path = "M " + " L ".join(f"{_f(px)} {_f(py)}" for px, py in points)
        dash = ' stroke-dasharray="6 4"' if dashed else ""
        self.parts.append(
            f'<path d="{path}" fill="none" stroke="{color}" stroke-width="1.4"{dash}/>'
        )
        x1, y1 = points[-2]
        x2, y2 = points[-1]
        dx, dy = x2 - x1, y2 - y1
        length = math.hypot(dx, dy) or 1.0
        ux, uy = dx / length, dy / length
        nx, ny = -uy, ux
        if head == "filled":
            b1 = (x2 - ux * 10 + nx * 4.6, y2 - uy * 10 + ny * 4.6)
            b2 = (x2 - ux * 10 - nx * 4.6, y2 - uy * 10 - ny * 4.6)
            pts = " ".join(f"{_f(px)},{_f(py)}" for px, py in (points[-1], b1, b2))
            self.parts.append(f'<polygon points="{pts}" fill="{color}"/>')
        elif head == "open":
            for sign in (1, -1):
                q = (x2 - ux * 11 + nx * 5.2 * sign, y2 - uy * 11 + ny * 5.2 * sign)
                self.parts.append(
                    f'<line x1="{_f(x2)}" y1="{_f(y2)}" x2="{_f(q[0])}" y2="{_f(q[1])}" '
                    f'stroke="{color}" stroke-width="1.4"/>'
                )
        self.edge_points.append((list(points), tuple(allow)))
        if label:
            if at is None:
                x1, y1 = points[0]
                x2, y2 = points[-1]
                at = ((x1 + x2) / 2, (y1 + y2) / 2 - 6)
            lines = str(label).split("\n")
            for index, line in enumerate(lines):
                yy = at[1] - (len(lines) - 1 - index) * 10.5
                self.label(at[0], yy, line, size=size, anchor=label_anchor)

    def transition(self, a, b, via=(), label=None, at=None, dashed=False,
                   head="filled", label_anchor="middle", size=9.8):
        pa = self._center(a) if isinstance(a, str) else tuple(a)
        pb = self._center(b) if isinstance(b, str) else tuple(b)
        mids = [pa] + [tuple(p) for p in via] + [pb]
        points = []
        points.append(self._boundary(a, mids[1]) if isinstance(a, str) else pa)
        points.extend(tuple(p) for p in via)
        points.append(self._boundary(b, mids[-2]) if isinstance(b, str) else pb)
        allow = tuple(k for k in (a, b) if isinstance(k, str))
        self.arrow(points, label=label, at=at, dashed=dashed, head=head,
                   allow=allow, label_anchor=label_anchor, size=size)

    # --------------------------------------------------------------- auditoria
    def audit(self):
        problems = list(self.issues)
        for points, allow in self.edge_points:
            for index in range(len(points) - 1):
                x1, y1 = points[index]
                x2, y2 = points[index + 1]
                for key, (bx, by, bw, bh) in self.boxes.items():
                    if key in allow:
                        continue
                    if _seg_hits_rect(x1, y1, x2, y2, bx, by, bw, bh):
                        problems.append(f"linea cruza la caja {key}")
        for (x0, y0, x1, y1, label) in self.label_rects:
            if x0 < 2 or x1 > self.width - 2 or y0 < 0 or y1 > self.height:
                problems.append(f"etiqueta fuera del lienzo: {label!r}")
            for key, (bx, by, bw, bh) in self.boxes.items():
                if x0 < bx + bw - 2 and x1 > bx + 2 and y0 < by + bh - 2 and y1 > by + 2:
                    problems.append(f"etiqueta {label!r} roza la caja {key}")
        # deduplicar conservando orden
        seen = []
        for item in problems:
            if item not in seen:
                seen.append(item)
        return seen

    def render(self):
        body = "\n".join(self.parts)
        return (
            f'<svg viewBox="0 0 {self.width} {self.height}" role="img" '
            f'aria-label="{esc(self.aria)}" xmlns="http://www.w3.org/2000/svg" '
            f'font-family="Segoe UI, system-ui, sans-serif">\n{body}\n</svg>'
        )


class SequenceDiagram:
    def __init__(self, width, heading, aria):
        self.width = width
        self.heading = heading
        self.aria = aria
        self.box_y = 46
        self.box_h = 42
        self.row_h = 38
        self.first_y = self.box_y + self.box_h + 30
        self.participants = {}
        self.order = []
        self.rows = []
        self.parts = []
        self.issues = []
        self.parts.append(
            f'<text x="20" y="24" font-size="12.5" font-weight="700" fill="var(--muted)">{esc(heading)}</text>'
        )

    def participant(self, key, x, name, sub=None, actor=False):
        w = max(text_width(name, 11.4, True), text_width(sub or "", 8.8)) + 32
        w = max(w, 92)
        if actor:
            w = max(w, 104)
        self.participants[key] = {"x": x, "w": w, "name": name, "sub": sub, "actor": actor}
        self.order.append(key)

    def message(self, a, b, text, dashed=False, kind="sync"):
        self.rows.append({"a": a, "b": b, "text": text, "dashed": dashed, "kind": kind})

    def render(self):
        n = len(self.rows)
        bottom = self.first_y + max(n, 1) * self.row_h + 4
        height = bottom + 14
        parts = list(self.parts)

        # cabeceras y lineas de vida
        for key in self.order:
            p = self.participants[key]
            x0 = p["x"] - p["w"] / 2
            parts.append(
                f'<rect x="{_f(x0)}" y="{self.box_y}" width="{p["w"]}" height="{self.box_h}" rx="9" '
                f'fill="var(--surface-2)" stroke="var(--line-strong)" stroke-width="1.3"/>'
            )
            name_y = self.box_y + (17 if p["sub"] else 25)
            parts.append(
                f'<text x="{_f(p["x"])}" y="{name_y}" text-anchor="middle" font-size="11.4" '
                f'font-weight="700" fill="var(--ink)">{esc(p["name"])}</text>'
            )
            if p["sub"]:
                parts.append(
                    f'<text x="{_f(p["x"])}" y="{self.box_y + 31}" text-anchor="middle" font-size="8.8" '
                    f'fill="var(--muted)">{esc(p["sub"])}</text>'
                )
            parts.append(
                f'<line x1="{_f(p["x"])}" y1="{self.box_y + self.box_h}" x2="{_f(p["x"])}" y2="{bottom}" '
                f'stroke="var(--line-strong)" stroke-width="1.1" stroke-dasharray="5 5"/>'
            )

        for index, row in enumerate(self.rows):
            y = self.first_y + index * self.row_h
            xa = self.participants[row["a"]]["x"]
            xb = self.participants[row["b"]]["x"]
            text = row["text"]
            if row["a"] == row["b"]:
                loop = (xa + 46, y - 10), (xa + 46, y + 12), (xa, y + 12)
                parts.append(
                    f'<path d="M {_f(xa)} {_f(y - 10)} H {_f(loop[0][0])} V {_f(loop[1][1])} H {_f(xa + 2)}" '
                    f'fill="none" stroke="var(--muted)" stroke-width="1.4"/>'
                )
                parts.append(
                    f'<polygon points="{_f(xa)},{_f(y + 12)} {_f(xa + 11)},{_f(y + 7.5)} {_f(xa + 11)},{_f(y + 16.5)}" '
                    f'fill="var(--muted)"/>'
                )
                label = text
                lx = xa + 54
                bb_x1 = lx + text_width(label, 9.8)
                if bb_x1 > self.width - 8:
                    self.issues.append(f"mensaje demasiado largo: {label!r}")
                parts.append(
                    f'<text x="{_f(lx)}" y="{_f(y + 2)}" font-size="9.8" fill="var(--ink)">{esc(label)}</text>'
                )
                continue

            direction = 1 if xb > xa else -1
            tip = xb - direction * 3
            parts.append(
                f'<line x1="{_f(xa + direction * 3)}" y1="{_f(y)}" x2="{_f(tip)}" y2="{_f(y)}" '
                f'stroke="var(--muted)" stroke-width="1.4"{" stroke-dasharray=\"6 4\"" if row["dashed"] else ""}/>'
            )
            if row["dashed"] or row["kind"] == "open":
                for sign in (1, -1):
                    parts.append(
                        f'<line x1="{_f(tip)}" y1="{_f(y)}" x2="{_f(tip - direction * 11)}" '
                        f'y2="{_f(y + sign * 5)}" stroke="var(--muted)" stroke-width="1.4"/>'
                    )
            else:
                parts.append(
                    f'<polygon points="{_f(tip)},{_f(y)} {_f(tip - direction * 11)},{_f(y - 4.6)} '
                    f'{_f(tip - direction * 11)},{_f(y + 4.6)}" fill="var(--muted)"/>'
                )

            mid = (xa + xb) / 2
            tw = text_width(text, 9.8)
            left = min(max(mid - tw / 2, 8), self.width - tw - 8)
            if tw > self.width - 20:
                self.issues.append(f"mensaje demasiado largo: {text!r}")
            parts.append(
                f'<text x="{_f(left)}" y="{_f(y - 7)}" font-size="9.8" fill="var(--ink)">{esc(text)}</text>'
            )

        # cabeceras superpuestas
        for i in range(len(self.order) - 1):
            a = self.participants[self.order[i]]
            b = self.participants[self.order[i + 1]]
            if a["x"] + a["w"] / 2 + 6 > b["x"] - b["w"] / 2:
                self.issues.append(f"cabeceras solapadas: {self.order[i]} y {self.order[i + 1]}")
        for key in self.order:
            p = self.participants[key]
            if p["x"] - p["w"] / 2 < 4 or p["x"] + p["w"] / 2 > self.width - 4:
                self.issues.append(f"cabecera fuera del lienzo: {key}")

        body = "\n".join(parts)
        svg = (
            f'<svg viewBox="0 0 {self.width} {height}" role="img" aria-label="{esc(self.aria)}" '
            f'xmlns="http://www.w3.org/2000/svg" font-family="Segoe UI, system-ui, sans-serif">\n'
            f"{body}\n</svg>"
        )
        return svg

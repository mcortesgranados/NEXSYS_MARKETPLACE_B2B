import { describe, expect, it } from "vitest";
import { canSee, visibleNav } from "@/lib/nav";

const sections = (roles: string[], permissions: string[] = []) =>
  visibleNav({ roles, permissions }).map((item) => item.section);

describe("navegacion por rol del portal (11 §2 y §4)", () => {
  it("ADMIN ve las cinco secciones, incluida administracion", () => {
    expect(sections(["ADMIN"])).toEqual(["catalog", "quotes", "orders", "invoices", "admin"]);
  });

  it("SALES y RESELLER ven catalogo, cotizaciones, ordenes y facturas, sin administracion", () => {
    expect(sections(["SALES"])).toEqual(["catalog", "quotes", "orders", "invoices"]);
    expect(sections(["RESELLER"])).toEqual(["catalog", "quotes", "orders", "invoices"]);
    expect(sections(["sales_manager"])).toEqual(["catalog", "quotes", "orders", "invoices"]);
  });

  it("FINANCE ve catalogo, ordenes y facturas (no cotizaciones)", () => {
    expect(sections(["FINANCE"])).toEqual(["catalog", "orders", "invoices"]);
  });

  it("VIEWER solo consulta catalogo, cotizaciones y facturas", () => {
    expect(sections(["VIEWER"])).toEqual(["catalog", "quotes", "invoices"]);
    expect(canSee({ roles: ["VIEWER"] }, "orders")).toBe(false);
  });

  it("un permiso explicito de /me habilita la seccion aunque el rol no la traiga", () => {
    expect(sections([], ["order:read"])).toEqual(["orders"]);
    expect(sections(["VIEWER"], ["ACCESS-POLICY:read"])).toContain("admin");
  });

  it("sin roles ni permisos no hay navegacion", () => {
    expect(visibleNav({ roles: [], permissions: [] })).toEqual([]);
    expect(visibleNav({})).toEqual([]);
  });
});

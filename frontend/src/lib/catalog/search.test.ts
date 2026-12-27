import { describe, expect, it } from "vitest";
import { attrPair, buildSearchQuery, buildSkuQuery, DEFAULT_PAGE_SIZE, skuHref, toggleAttr } from "@/lib/catalog/search";

describe("parametros de busqueda del catalogo (FE-02)", () => {
  it("construye la query string del contrato con q, attrs, page y size", () => {
    const query = buildSearchQuery({
      partnerId: "p-1",
      q: "  portátil 16 GB  ",
      attrs: ["ram_gb=16", "storage_gb=512"],
      page: 2
    });

    const params = new URLSearchParams(query);
    expect(params.get("partnerId")).toBe("p-1");
    expect(params.get("q")).toBe("portátil 16 GB");
    expect(params.get("attrs")).toBe("ram_gb=16,storage_gb=512");
    expect(params.get("page")).toBe("2");
    expect(params.get("size")).toBe(String(DEFAULT_PAGE_SIZE));
  });

  it("omite q vacio y attrs vacios y acota page a cero", () => {
    const params = new URLSearchParams(buildSearchQuery({ partnerId: "p-1", q: "   ", attrs: [], page: -3 }));

    expect(params.has("q")).toBe(false);
    expect(params.has("attrs")).toBe(false);
    expect(params.get("page")).toBe("0");
  });

  it("toggleAttr agrega sin duplicar y quita al repetir", () => {
    expect(toggleAttr([], "ram_gb=16")).toEqual(["ram_gb=16"]);
    expect(toggleAttr(["ram_gb=16"], "ram_gb=16")).toEqual([]);
    expect(toggleAttr(["ram_gb=16"], "ram_gb=32")).toEqual(["ram_gb=16", "ram_gb=32"]);
    expect(attrPair("ram_gb", "16")).toBe("ram_gb=16");
  });

  it("la ficha de SKU usa la misma busqueda con skuId y conserva el partner en el enlace", () => {
    const params = new URLSearchParams(buildSkuQuery("p-1", "s-1"));
    expect(params.get("partnerId")).toBe("p-1");
    expect(params.get("skuId")).toBe("s-1");
    expect(params.get("size")).toBe("1");
    expect(skuHref("p-1", "s-1")).toBe("/catalog/s-1?partnerId=p-1");
  });
});

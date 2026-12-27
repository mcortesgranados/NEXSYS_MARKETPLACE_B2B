// @vitest-environment jsdom
import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { SkuDetail } from "@/components/catalog/SkuDetail";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

const SKU = {
  items: [
    {
      skuId: "s-1",
      skuCode: "NEX-LAP14-16-512",
      name: "Laptop 16GB 512GB",
      productName: "Portátil Nexsys 14",
      categoryName: "Laptops",
      licenseType: "PERPETUAL",
      uom: "UNIT",
      attributes: { ram_gb: "16", storage_gb: "512" }
    }
  ],
  page: 0,
  size: 1,
  totalElements: 1,
  totalPages: 1,
  eligibleCount: 3,
  facets: {}
};

const CALCULO = {
  id: "calc-1",
  partnerId: "p-1",
  skuId: "s-1",
  quantity: 3,
  currency: "COP",
  basePrice: "3000.0000",
  discountTotal: "200.0000",
  finalPrice: "2800.00",
  priceListVersion: 2,
  inputsHash: "hash-1",
  calculatedAt: "2026-12-26T15:00:00Z",
  asOf: "2026-12-26",
  validUntil: "2026-12-27T03:00:00Z",
  requiresApproval: true,
  effectiveCapPercent: "20.0000",
  discountCapApplied: true,
  approvalId: "ap-1",
  breakdown: [
    { step: 1, code: "PRICE_LIST", label: "Lista de precios", base: "", rate: "", result: "Lista pública", detail: "version=2" },
    { step: 2, code: "BASE_PRICE", label: "Precio base", base: "1000.0000", rate: "PER_UNIT x 3", result: "3000.0000", detail: "basis=PER_UNIT" },
    { step: 3, code: "RULES", label: "Reglas de precio", base: "3000.0000", rate: "1", result: "2800.0000", detail: "Reglas aplicadas: r-1" },
    { step: 4, code: "DISCOUNT_CAP", label: "Tope y aprobacion", base: "2800.0000", rate: "20.0000", result: "2800.0000", detail: "requiere aprobacion" },
    { step: 5, code: "FLOOR", label: "Piso de precio", base: "2800.0000", rate: "0", result: "2800.0000", detail: "Sin piso" },
    { step: 6, code: "ROUNDING", label: "Redondeo", base: "2800.0000", rate: "2", result: "2800.00", detail: "HALF_UP a 2 decimales (COP)" },
    { step: 7, code: "PERSISTENCE", label: "Persistencia", base: "2800.00", rate: "", result: "2800.00", detail: "inputsHash=hash-1" }
  ]
};

describe("SkuDetail (FE-02)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("carga el SKU elegible, pide el precio al API y muestra importes, vigencia, aprobacion y desglose", async () => {
    fetchMock.mockImplementation((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/pricing/calculations")) {
        return Promise.resolve(jsonResponse(CALCULO, 201));
      }
      return Promise.resolve(jsonResponse(SKU));
    });

    render(<SkuDetail locale="es" skuId="s-1" partnerId="p-1" />);

    expect(await screen.findByText("Portátil Nexsys 14")).toBeInTheDocument();
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain("/api/bff/catalog/search?");
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain("skuId=s-1");
    expect(screen.getByText("ram_gb=16")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Cantidad"), { target: { value: "3" } });
    fireEvent.submit(screen.getByRole("button", { name: "Calcular precio" }).closest("form") as HTMLFormElement);

    const finalPrice = await screen.findByTestId("final-price");
    expect(finalPrice).toHaveAttribute("value", "2800.00");
    expect(finalPrice.textContent).toMatch(/2\.800,00/u);
    expect(screen.getByTestId("base-price")).toHaveTextContent(/3\.000,00/u);
    expect(screen.getByTestId("valid-until")).toHaveTextContent(/27/u);
    expect(screen.getByTestId("approval-required")).toHaveTextContent("ap-1");
    expect(screen.getByText("Redondeo")).toBeInTheDocument();
    expect(screen.getByText(/no recalcula/u)).toBeInTheDocument();

    const postCall = fetchMock.mock.calls.find((call) => String(call[0]).includes("/pricing/calculations"));
    expect(postCall?.[1]).toMatchObject({ method: "POST" });
    expect(JSON.parse(String((postCall?.[1] as RequestInit).body))).toEqual({
      partnerId: "p-1",
      skuId: "s-1",
      quantity: 3
    });
  });

  it("avisa cuando el SKU no esta disponible para el partner (busqueda vacia)", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ items: [], page: 0, size: 1, totalElements: 0, totalPages: 0, eligibleCount: 0, facets: {} })
    );

    render(<SkuDetail locale="es" skuId="s-x" partnerId="p-1" />);

    expect(await screen.findByText("Este SKU no está disponible para tu partner.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Volver al catálogo" })).toBeInTheDocument();
  });

  it("muestra el ProblemAlert del precio cuando el API responde 422", async () => {
    fetchMock.mockImplementation((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/pricing/calculations")) {
        return Promise.resolve(
          jsonResponse(
            { title: "Sin precio", status: 422, code: "PRICE_NOT_FOUND", correlationId: "corr-422" },
            422
          )
        );
      }
      return Promise.resolve(jsonResponse(SKU));
    });

    render(<SkuDetail locale="es" skuId="s-1" partnerId="p-1" />);
    await screen.findByText("Portátil Nexsys 14");

    fireEvent.submit(screen.getByRole("button", { name: "Calcular precio" }).closest("form") as HTMLFormElement);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveAttribute("data-problem-code", "PRICE_NOT_FOUND");
    expect(screen.getByTestId("correlation-id")).toHaveTextContent("corr-422");
    expect(screen.queryByTestId("final-price")).toBeNull();
  });
});

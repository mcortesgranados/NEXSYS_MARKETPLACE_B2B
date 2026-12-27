// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CatalogSearch } from "@/components/catalog/CatalogSearch";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

const RESULTADO = {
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
  size: 20,
  totalElements: 25,
  totalPages: 2,
  eligibleCount: 3,
  facets: { ram_gb: { "16": 2, "32": 1 } }
};

describe("CatalogSearch (FE-02)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("muestra resultados, facetas, elegibles y pagina usando el BFF", async () => {
    fetchMock.mockResolvedValue(jsonResponse(RESULTADO));

    render(<CatalogSearch locale="es" partnerId="p-1" />);

    expect(await screen.findByText("Portátil Nexsys 14")).toBeInTheDocument();
    const link = screen.getByRole("link", { name: "Portátil Nexsys 14" });
    expect(link).toHaveAttribute("href", "/catalog/s-1?partnerId=p-1");
    expect(screen.getByText("NEX-LAP14-16-512 · Laptop 16GB 512GB")).toBeInTheDocument();
    expect(screen.getByTestId("eligible-count")).toHaveTextContent("3");
    const facet = screen.getByRole("button", { name: "ram_gb: 16 (2)" });
    expect(facet).toHaveAttribute("aria-pressed", "false");
    expect(screen.getByTestId("page-info")).toHaveTextContent("Página 1 de 2");
    const calledUrl = String(fetchMock.mock.calls[0]?.[0]);
    expect(calledUrl).toContain("/api/bff/catalog/search?");
    expect(calledUrl).toContain("partnerId=p-1");
    expect(calledUrl).toContain("page=0");
  });

  it("filtra por faceta y avanza de pagina", async () => {
    fetchMock.mockImplementation(() => Promise.resolve(jsonResponse(RESULTADO)));
    render(<CatalogSearch locale="es" partnerId="p-1" />);
    await screen.findByText("Portátil Nexsys 14");

    fireEvent.click(screen.getByRole("button", { name: "ram_gb: 16 (2)" }));
    await waitFor(() => {
      const last = String(fetchMock.mock.calls.at(-1)?.[0]);
      expect(last).toContain("attrs=ram_gb%3D16");
      expect(last).toContain("page=0");
    });
    expect(screen.getByRole("button", { name: "ram_gb: 16 (2)" })).toHaveAttribute("aria-pressed", "true");

    fireEvent.click(screen.getByRole("button", { name: "Siguiente" }));
    await waitFor(() => {
      expect(String(fetchMock.mock.calls.at(-1)?.[0])).toContain("page=1");
    });
  });

  it("estado vacio cuando el partner no tiene SKU autorizados", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0, eligibleCount: 0, facets: {} })
    );

    render(<CatalogSearch locale="es" partnerId="p-1" />);

    expect(await screen.findByText("No hay SKU que coincidan con la búsqueda.")).toBeInTheDocument();
    expect(screen.getByText(/autorización y el contrato/u)).toBeInTheDocument();
    expect(screen.getByTestId("eligible-count")).toHaveTextContent("0");
    expect(screen.queryByTestId("catalog-results")).toBeNull();
  });

  it("muestra el ProblemAlert con code y correlationId si el API deniega (403)", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(
        { title: "Accion no autorizada", status: 403, code: "NOT_AUTHORIZED", correlationId: "corr-7" },
        403
      )
    );

    render(<CatalogSearch locale="es" partnerId="p-1" />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveAttribute("data-problem-code", "NOT_AUTHORIZED");
    expect(screen.getByTestId("correlation-id")).toHaveTextContent("corr-7");
  });

  it("pide el partner cuando no viene en la URL y no consulta hasta tenerlo", async () => {
    fetchMock.mockResolvedValue(jsonResponse(RESULTADO));

    render(<CatalogSearch locale="es" partnerId="" />);

    expect(screen.getByText(/Indica el partner/u)).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText("Partner (UUID)"), { target: { value: " p-9 " } });
    fireEvent.submit(screen.getByRole("button", { name: "Usar partner" }).closest("form") as HTMLFormElement);

    await waitFor(() => {
      expect(String(fetchMock.mock.calls[0]?.[0])).toContain("partnerId=p-9");
    });
  });
});

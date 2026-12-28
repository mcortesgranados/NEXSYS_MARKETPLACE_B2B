// @vitest-environment jsdom
import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { QuoteList } from "@/components/quotes/QuoteList";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

describe("listado de cotizaciones del portal (FE-04)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("pinta las cotizaciones con su version vigente, total y enlace al detalle", async () => {
    fetchMock.mockImplementation(() =>
      Promise.resolve(
        jsonResponse({
          items: [
            {
              id: "q-1",
              number: 7,
              partnerId: "p-1",
              currency: "COP",
              status: "SENT",
              currentVersion: 2,
              total: "5000.0000",
              validUntil: "2026-12-31T23:59:00Z",
              createdAt: "2026-12-27T10:00:00Z"
            }
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1
        })
      )
    );

    render(<QuoteList locale="es" />);
    expect((await screen.findByTestId("quote-number")).textContent).toBe("7");
    expect(screen.getByTestId("quote-status").textContent).toBe("SENT");
    expect(document.querySelector('data[value="5000.0000"]')?.textContent).toContain("5.000,00");
    const link = screen.getByRole("link", { name: "Abrir" });
    expect(link.getAttribute("href")).toBe("/quotes/q-1");
  });

  it("muestra el estado vacio cuando el tenant no tiene cotizaciones", async () => {
    fetchMock.mockImplementation(() =>
      Promise.resolve(jsonResponse({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }))
    );
    render(<QuoteList locale="es" />);
    await screen.findByText("No hay cotizaciones todavía.");
    expect(screen.getByText("Crea una cotización desde el carrito para verla aquí.")).toBeTruthy();
  });
});

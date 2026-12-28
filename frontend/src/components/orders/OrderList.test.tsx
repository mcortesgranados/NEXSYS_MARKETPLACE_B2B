// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { OrderList } from "@/components/orders/OrderList";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

describe("listado de ordenes del portal (FE-05)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("pinta las ordenes de la pagina con enlace al detalle y al cambiar el filtro pide status al API", async () => {
    fetchMock.mockImplementation((url: string) => {
      if (url.includes("status=DRAFT")) {
        return Promise.resolve(
          jsonResponse({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })
        );
      }
      return Promise.resolve(
        jsonResponse({
          items: [
            {
              id: "11111111-2222-3333-4444-555555555555",
              partnerId: "p-1",
              status: "CONFIRMED",
              currency: "COP",
              total: "7990000.0000",
              creditStatus: "APPROVED",
              quoteId: "q-1",
              createdAt: "2026-12-28T09:00:00Z"
            }
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1
        })
      );
    });

    render(<OrderList locale="es" />);
    expect((await screen.findByTestId("order-status")).textContent).toBe("CONFIRMED");
    expect(String(fetchMock.mock.calls[0]?.[0])).toBe("/api/bff/orders?page=0&size=20");
    const link = screen.getByRole("link", { name: "Abrir" });
    expect(link.getAttribute("href")).toBe("/orders/11111111-2222-3333-4444-555555555555");

    fireEvent.change(screen.getByLabelText("Filtrar por estado"), { target: { value: "DRAFT" } });
    expect(await screen.findByText("No hay órdenes todavía.")).toBeTruthy();
    await waitFor(() =>
      expect(fetchMock.mock.calls.some((call) => String(call[0]).includes("/orders?page=0&size=20&status=DRAFT"))).toBe(true)
    );
  });

  it("un error del listado se muestra como ProblemAlert por code", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ title: "Forbidden", status: 403, code: "FORBIDDEN", correlationId: "corr-3" }, 403)
    );

    render(<OrderList locale="es" />);
    const alert = await screen.findByRole("alert");
    expect(alert.getAttribute("data-problem-code")).toBe("FORBIDDEN");
    expect(screen.getByTestId("correlation-id").textContent).toBe("corr-3");
  });
});

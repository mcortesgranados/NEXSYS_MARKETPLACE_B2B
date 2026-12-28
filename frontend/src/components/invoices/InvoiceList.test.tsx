// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { InvoiceList } from "@/components/invoices/InvoiceList";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

describe("listado de facturas del portal (FE-06)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("pinta las facturas con enlace al detalle y al cambiar el filtro pide status al API", async () => {
    fetchMock.mockImplementation((url: string) => {
      if (url.includes("status=PAID")) {
        return Promise.resolve(jsonResponse([]));
      }
      return Promise.resolve(
        jsonResponse([
          {
            id: "11111111-2222-3333-4444-555555555555",
            invoiceNumber: "INV-2026-000001",
            status: "ISSUED",
            partnerId: "p-1",
            currency: "COP",
            total: 5990000,
            outstandingAmount: 5990000,
            issuedAt: "2026-12-28T09:00:00Z",
            dueAt: "2027-01-27"
          }
        ])
      );
    });

    render(<InvoiceList locale="es" />);
    expect((await screen.findByTestId("invoice-status")).textContent).toBe("ISSUED");
    expect(screen.getByTestId("invoice-number").textContent).toBe("INV-2026-000001");
    expect(screen.getByTestId("invoice-outstanding").textContent).toContain("5.990.000");
    expect(String(fetchMock.mock.calls[0]?.[0])).toBe("/api/bff/invoices");
    const link = screen.getByRole("link", { name: "Abrir" });
    expect(link.getAttribute("href")).toBe("/invoices/11111111-2222-3333-4444-555555555555");

    fireEvent.change(screen.getByLabelText("Filtrar por estado"), { target: { value: "PAID" } });
    expect(await screen.findByText("No hay facturas todavía.")).toBeTruthy();
    expect(screen.getByText("Las facturas nacen de órdenes cumplidas o de suscripciones activas.")).toBeTruthy();
    await waitFor(() => expect(fetchMock.mock.calls.some((call) => String(call[0]).includes("/invoices?status=PAID"))).toBe(true));
  });

  it("un 403 FORBIDDEN del listado se muestra como ProblemAlert por code", async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ title: "Forbidden", status: 403, code: "FORBIDDEN", correlationId: "corr-7" }, 403)
    );

    render(<InvoiceList locale="es" />);
    const alert = await screen.findByRole("alert");
    expect(alert.getAttribute("data-problem-code")).toBe("FORBIDDEN");
    expect(alert.textContent).toContain("Tu rol no tiene permiso para esta acción.");
  });
});

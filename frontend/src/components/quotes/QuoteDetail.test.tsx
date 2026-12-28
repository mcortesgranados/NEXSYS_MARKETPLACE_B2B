// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { QuoteDetail } from "@/components/quotes/QuoteDetail";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function quote(status: string, versionNumber: number, versionStatus = "ACTIVE") {
  return {
    id: "q-1",
    number: 7,
    partnerId: "p-1",
    currency: "COP",
    status,
    currentVersion: versionNumber,
    createdAt: "2026-12-27T10:00:00Z",
    versionId: "v-1",
    versionNumber,
    versionStatus,
    subtotal: "2000.0000",
    discountTotal: "0.0000",
    taxTotal: "0.0000",
    total: "2000.0000",
    validUntil: "2026-12-31T23:59:00Z",
    snapshotHash: "abc123",
    lines: [
      {
        id: "l-1",
        skuId: "s-1",
        quantity: 2,
        termMonths: null,
        unitPrice: "1000.0000",
        discountPercent: "0.0000",
        discountAmount: "0.0000",
        taxRate: "0.0000",
        taxAmount: "0.0000",
        total: "2000.0000",
        priceCalculationId: "calc-1",
        priceValidUntil: "2026-12-29T10:00:00Z"
      }
    ]
  };
}

describe("detalle de cotizacion del portal (FE-04)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("ADMIN en DRAFT ve enviar a aprobacion y cancelar; al enviar pasa a PENDING_APPROVAL y ofrece aprobar o rechazar", async () => {
    let current = quote("DRAFT", 1);
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (url.endsWith("/transitions")) {
        return Promise.resolve(jsonResponse([{ fromStatus: "DRAFT", toStatus: "PENDING_APPROVAL", occurredAt: "2026-12-27T11:00:00Z" }]));
      }
      if (init?.method === "POST" && url.endsWith("/request-approval")) {
        current = quote("PENDING_APPROVAL", 1);
        return Promise.resolve(jsonResponse(current));
      }
      return Promise.resolve(jsonResponse(current));
    });

    render(<QuoteDetail locale="es" quoteId="q-1" roles={["ADMIN"]} />);
    expect((await screen.findByTestId("quote-state")).textContent).toBe("DRAFT");
    expect(screen.getByRole("button", { name: "Cancelar cotización" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Aprobar" })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Enviar a aprobación" }));
    await waitFor(() => expect(screen.getByTestId("quote-state").textContent).toBe("PENDING_APPROVAL"));
    expect(screen.getByRole("button", { name: "Aprobar" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Rechazar" })).toBeTruthy();

    const call = fetchMock.mock.calls.find((item) => String(item[0]).endsWith("/request-approval"));
    expect(String(call?.[0])).toBe("/api/bff/quotes/q-1/request-approval");
    expect(new Headers(call?.[1]?.headers).get("If-Match")).toBe("\"1\"");
  });

  it("RESELLER en PENDING_APPROVAL no ve aprobar ni rechazar y se le explica por que", async () => {
    fetchMock.mockImplementation((url: string) =>
      Promise.resolve(jsonResponse(url.endsWith("/transitions") ? [] : quote("PENDING_APPROVAL", 1)))
    );
    render(<QuoteDetail locale="es" quoteId="q-1" roles={["RESELLER"]} />);
    await screen.findByTestId("quote-state");
    expect(screen.queryByRole("button", { name: "Aprobar" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Rechazar" })).toBeNull();
    expect(screen.getByText("Solo ADMIN o SALES_MANAGER pueden aprobar o rechazar.")).toBeTruthy();
    expect(screen.getByRole("button", { name: "Cancelar cotización" })).toBeTruthy();
  });

  it("aceptar una cotizacion SENT vencida muestra el ProblemAlert QUOTE_EXPIRED del API", async () => {
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (url.endsWith("/transitions")) {
        return Promise.resolve(jsonResponse([]));
      }
      if (init?.method === "POST" && url.endsWith("/accept")) {
        return Promise.resolve(
          jsonResponse({ title: "Quote expired", status: 409, code: "QUOTE_EXPIRED", correlationId: "corr-7" }, 409)
        );
      }
      return Promise.resolve(jsonResponse(quote("SENT", 1)));
    });

    render(<QuoteDetail locale="es" quoteId="q-1" roles={["RESELLER"]} />);
    await screen.findByTestId("quote-state");
    fireEvent.click(screen.getByRole("button", { name: "Aceptar" }));
    const alert = await screen.findByRole("alert");
    expect(alert.getAttribute("data-problem-code")).toBe("QUOTE_EXPIRED");
    expect(screen.getByTestId("quote-state").textContent).toBe("SENT");
  });
});

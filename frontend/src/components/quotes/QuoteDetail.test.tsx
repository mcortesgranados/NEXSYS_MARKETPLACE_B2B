// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { QuoteDetail } from "@/components/quotes/QuoteDetail";

const { pushMock } = vi.hoisted(() => ({ pushMock: vi.fn() }));
vi.mock("next/navigation", () => ({ useRouter: () => ({ push: pushMock }) }));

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

  it("ACCEPTED ofrece crear la orden con Idempotency-Key estable entre reintentos y navega a la orden creada", async () => {
    pushMock.mockReset();
    const keys: string[] = [];
    let attempts = 0;
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (url.endsWith("/transitions")) {
        return Promise.resolve(jsonResponse([]));
      }
      if (init?.method === "POST" && url.endsWith("/versions/2/convert")) {
        attempts += 1;
        keys.push(new Headers(init.headers).get("Idempotency-Key") ?? "");
        if (attempts === 1) {
          return Promise.resolve(jsonResponse({ title: "Server error", status: 500, code: "INTERNAL_ERROR" }, 500));
        }
        return Promise.resolve(jsonResponse({ id: "o-9" }, 201));
      }
      return Promise.resolve(jsonResponse(quote("ACCEPTED", 2)));
    });

    render(<QuoteDetail locale="es" quoteId="q-1" roles={["RESELLER"]} />);
    expect((await screen.findByTestId("quote-state")).textContent).toBe("ACCEPTED");

    fireEvent.click(screen.getByRole("button", { name: "Crear orden" }));
    await waitFor(() => expect(screen.getByRole("alert").getAttribute("data-problem-code")).toBe("INTERNAL_ERROR"));
    expect(pushMock).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Crear orden" }));
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/orders/o-9"));
    expect(keys).toHaveLength(2);
    expect(keys[0]).toMatch(/^[0-9a-f-]{36}$/);
    expect(keys[1]).toBe(keys[0]);
  });

  it("un 409 QUOTE_EXPIRED al crear la orden abre el dialogo de conflicto y recargar trae el estado real", async () => {
    let current = quote("ACCEPTED", 1);
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (url.endsWith("/transitions")) {
        return Promise.resolve(jsonResponse([]));
      }
      if (init?.method === "POST" && url.endsWith("/versions/1/convert")) {
        return Promise.resolve(
          jsonResponse({ title: "Quote expired", status: 409, code: "QUOTE_EXPIRED", correlationId: "corr-5" }, 409)
        );
      }
      return Promise.resolve(jsonResponse(current));
    });

    render(<QuoteDetail locale="es" quoteId="q-1" roles={["ADMIN"]} />);
    await screen.findByTestId("quote-state");
    fireEvent.click(screen.getByRole("button", { name: "Crear orden" }));

    const dialog = await screen.findByRole("dialog");
    expect(dialog.textContent).toContain("QUOTE_EXPIRED");
    expect(dialog.textContent).toContain("corr-5");
    current = quote("EXPIRED", 1);
    fireEvent.click(within(dialog).getByRole("button", { name: "Recargar" }));

    await waitFor(() => expect(screen.getByTestId("quote-state").textContent).toBe("EXPIRED"));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.queryByRole("button", { name: "Crear orden" })).toBeNull();
  });
});

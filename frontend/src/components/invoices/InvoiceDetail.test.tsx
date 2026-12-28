// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { InvoiceDetail } from "@/components/invoices/InvoiceDetail";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function invoice(status: string, overrides: Record<string, unknown> = {}) {
  return {
    id: "i-1",
    partnerId: "p-1",
    sourceType: "ORDER",
    orderId: "o-1",
    invoiceNumber: "INV-2026-000001",
    status,
    currency: "COP",
    subtotal: 5033613,
    taxTotal: 956387,
    roundingTotal: 0,
    total: 5990000,
    paidAmount: 0,
    creditedAmount: 0,
    outstandingAmount: 5990000,
    issuedAt: "2026-12-28T09:00:00Z",
    dueAt: "2027-01-27",
    version: 0,
    lines: [
      {
        id: "il-1",
        lineNo: 1,
        orderLineId: "ol-1",
        description: "Portátil empresarial 16 GB / 512 GB",
        quantity: 2,
        unitPrice: 2516806.5,
        netAmount: 5033613,
        taxRate: 19,
        taxAmount: 956387,
        roundingAdjustment: 0,
        total: 5990000
      }
    ],
    creditNotes: [],
    payments: [],
    ...overrides
  };
}

describe("detalle de factura del portal (FE-06)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("FINANCE registra un pago con Idempotency-Key y el detalle se recarga con el nuevo saldo", async () => {
    let current: Record<string, unknown> = invoice("ISSUED");
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url.endsWith("/invoices/i-1/payments")) {
        const body = JSON.parse(String(init.body)) as { paymentReference: string; amount: number };
        current = invoice("PARTIALLY_PAID", {
          paidAmount: body.amount,
          outstandingAmount: 4990000,
          payments: [
            {
              id: "pay-1",
              paymentReference: body.paymentReference,
              amount: body.amount,
              allocatedAt: "2026-12-28T10:00:00Z"
            }
          ]
        });
        return Promise.resolve(jsonResponse(current));
      }
      return Promise.resolve(jsonResponse(current));
    });

    render(<InvoiceDetail locale="es" invoiceId="i-1" roles={["FINANCE"]} />);
    expect((await screen.findByTestId("invoice-state")).textContent).toBe("ISSUED");
    expect(screen.getByTestId("invoice-outstanding").textContent).toContain("5.990.000");
    expect(screen.getByText("Sin pagos aplicados.")).toBeTruthy();
    expect(screen.getByText("Portátil empresarial 16 GB / 512 GB")).toBeTruthy();

    const form = screen.getByRole("form", { name: "Registrar pago" });
    // Validacion local: sin referencia no se llama al API.
    fireEvent.click(within(form).getByRole("button", { name: "Registrar pago" }));
    expect(await screen.findByText("La referencia de pago es obligatoria.")).toBeTruthy();
    expect(fetchMock.mock.calls.some((call) => call[1]?.method === "POST")).toBe(false);

    fireEvent.change(within(form).getByLabelText("Referencia de pago"), { target: { value: "REF-001" } });
    fireEvent.change(within(form).getByLabelText("Importe"), { target: { value: "1000000" } });
    fireEvent.click(within(form).getByRole("button", { name: "Registrar pago" }));

    await waitFor(() => expect(screen.getByTestId("invoice-state").textContent).toBe("PARTIALLY_PAID"));
    expect(screen.getByTestId("invoice-outstanding").textContent).toContain("4.990.000");
    expect(screen.getByTestId("invoice-paid").textContent).toContain("1.000.000");
    expect(await screen.findByText("REF-001")).toBeTruthy();

    const post = fetchMock.mock.calls.find((call) => call[1]?.method === "POST");
    expect(String(post?.[0])).toBe("/api/bff/invoices/i-1/payments");
    const key = new Headers(post?.[1]?.headers).get("Idempotency-Key");
    expect(key).toBeTruthy();
    expect(new Headers(post?.[1]?.headers).get("content-type")).toBe("application/json");
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({ paymentReference: "REF-001", amount: 1000000 });
    const gets = fetchMock.mock.calls.filter(
      (call) => String(call[0]).endsWith("/invoices/i-1") && (!call[1]?.method || call[1]?.method === "GET")
    );
    expect(gets).toHaveLength(2);
  });

  it("un 409 CONCURRENT_MODIFICATION abre el dialogo y reintentar reutiliza la misma Idempotency-Key", async () => {
    const keys: string[] = [];
    let attempts = 0;
    let current: Record<string, unknown> = invoice("ISSUED");
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url.endsWith("/invoices/i-1/payments")) {
        keys.push(new Headers(init.headers).get("Idempotency-Key") ?? "");
        attempts += 1;
        if (attempts === 1) {
          return Promise.resolve(
            jsonResponse(
              { title: "Concurrent modification", status: 409, code: "CONCURRENT_MODIFICATION", correlationId: "corr-2" },
              409
            )
          );
        }
        current = invoice("PAID", { paidAmount: 5990000, outstandingAmount: 0 });
        return Promise.resolve(jsonResponse(current));
      }
      return Promise.resolve(jsonResponse(current));
    });

    render(<InvoiceDetail locale="es" invoiceId="i-1" roles={["ADMIN"]} />);
    await screen.findByTestId("invoice-state");

    const form = screen.getByRole("form", { name: "Registrar pago" });
    fireEvent.change(within(form).getByLabelText("Referencia de pago"), { target: { value: "REF-002" } });
    fireEvent.change(within(form).getByLabelText("Importe"), { target: { value: "5990000" } });
    fireEvent.click(within(form).getByRole("button", { name: "Registrar pago" }));

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("CONCURRENT_MODIFICATION")).toBeTruthy();
    expect(within(dialog).getByText("Alguien más cambió el registro; recarga y reintenta.")).toBeTruthy();
    expect(within(dialog).getByText("corr-2")).toBeTruthy();
    expect(screen.getByTestId("invoice-state").textContent).toBe("ISSUED");

    fireEvent.click(within(dialog).getByRole("button", { name: "Reintentar pago" }));
    await waitFor(() => expect(screen.getByTestId("invoice-state").textContent).toBe("PAID"));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(keys).toHaveLength(2);
    expect(keys[0]).toBeTruthy();
    expect(keys[0]).toBe(keys[1]);
  });

  it("un 422 CREDIT_NOTE_EXCEEDS_BALANCE abre el dialogo y recargar trae la factura actualizada", async () => {
    let gets = 0;
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url.endsWith("/invoices/i-1/credit-notes")) {
        return Promise.resolve(
          jsonResponse(
            { title: "Credit note exceeds balance", status: 422, code: "CREDIT_NOTE_EXCEEDS_BALANCE", correlationId: "corr-5" },
            422
          )
        );
      }
      gets += 1;
      if (gets > 1) {
        return Promise.resolve(jsonResponse(invoice("PAID", { paidAmount: 5990000, outstandingAmount: 0 })));
      }
      return Promise.resolve(jsonResponse(invoice("ISSUED")));
    });

    render(<InvoiceDetail locale="es" invoiceId="i-1" roles={["FINANCE"]} />);
    expect((await screen.findByTestId("invoice-state")).textContent).toBe("ISSUED");

    const form = screen.getByRole("form", { name: "Emitir nota crédito" });
    fireEvent.change(within(form).getByLabelText("Motivo"), { target: { value: "Ajuste comercial" } });
    fireEvent.change(within(form).getByLabelText("Importe"), { target: { value: "9000000" } });
    fireEvent.click(within(form).getByRole("button", { name: "Emitir nota crédito" }));

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("CREDIT_NOTE_EXCEEDS_BALANCE")).toBeTruthy();
    expect(within(dialog).getByText("La nota crédito supera el saldo de la factura.")).toBeTruthy();
    expect(within(dialog).getByText("Recarga la factura para ver su saldo actual antes de reintentar.")).toBeTruthy();
    expect(screen.getByTestId("invoice-state").textContent).toBe("ISSUED");

    fireEvent.click(within(dialog).getByRole("button", { name: "Recargar factura" }));
    await waitFor(() => expect(screen.getByTestId("invoice-state").textContent).toBe("PAID"));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.getByTestId("invoice-outstanding").textContent).toContain("0");
    const post = fetchMock.mock.calls.find((call) => call[1]?.method === "POST");
    expect(String(post?.[0])).toBe("/api/bff/invoices/i-1/credit-notes");
    expect(new Headers(post?.[1]?.headers).get("Idempotency-Key")).toBeNull();
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({ reason: "Ajuste comercial", amount: 9000000 });
  });

  it("RESELLER consulta la factura pero no ve los formularios de pago ni de nota crédito", async () => {
    fetchMock.mockResolvedValue(jsonResponse(invoice("ISSUED")));

    render(<InvoiceDetail locale="es" invoiceId="i-1" roles={["RESELLER"]} />);
    await screen.findByTestId("invoice-state");

    expect(screen.queryByRole("form", { name: "Registrar pago" })).toBeNull();
    expect(screen.queryByRole("form", { name: "Emitir nota crédito" })).toBeNull();
    expect(screen.getByText("Tu rol puede consultar la factura pero no registrar pagos ni notas crédito.")).toBeTruthy();
  });
});

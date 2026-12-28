// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { OrderDetail } from "@/components/orders/OrderDetail";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

type HistoryEntry = {
  fromStatus: string | null;
  toStatus: string;
  reason: string;
  actorId: string;
  occurredAt: string;
};

function order(status: string, creditStatus = "PENDING") {
  const history: HistoryEntry[] = [
    {
      fromStatus: null,
      toStatus: "DRAFT",
      reason: "Orden creada",
      actorId: "11111111-1111-1111-1111-111111111111",
      occurredAt: "2026-12-28T09:00:00Z"
    }
  ];
  return {
    id: "o-1",
    partnerId: "p-1",
    quoteId: "q-1",
    status,
    currency: "COP",
    subtotal: 8500000,
    discountTotal: 510000,
    taxTotal: 0,
    total: 7990000,
    creditStatus,
    idempotencyKey: "key-1",
    version: 0,
    createdAt: "2026-12-28T09:00:00Z",
    updatedAt: "2026-12-28T09:00:00Z",
    lines: [
      {
        id: "l-1",
        lineNo: 1,
        skuId: "s-1",
        quantity: 2,
        termMonths: 12,
        unitPrice: 4250000,
        discountAmount: 510000,
        taxAmount: 0,
        total: 7990000,
        status: "OPEN"
      }
    ],
    history
  };
}

describe("detalle de orden del portal (FE-05)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("ADMIN en DRAFT ve confirmar y cancelar; al confirmar con motivo la orden pasa a CONFIRMED y suma la linea de tiempo", async () => {
    let current = order("DRAFT");
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url.endsWith("/orders/o-1/confirm")) {
        current = order("CONFIRMED", "APPROVED");
        current.history = [
          ...current.history,
          {
            fromStatus: "DRAFT",
            toStatus: "PENDING_VALIDATION",
            reason: "Envio a validacion",
            actorId: "a-1",
            occurredAt: "2026-12-28T09:01:00Z"
          },
          {
            fromStatus: "PENDING_VALIDATION",
            toStatus: "CONFIRMED",
            reason: "Credito y reserva verificados",
            actorId: "a-1",
            occurredAt: "2026-12-28T09:01:00.000001Z"
          }
        ];
        return Promise.resolve(jsonResponse(current));
      }
      return Promise.resolve(jsonResponse(current));
    });

    render(<OrderDetail locale="es" orderId="o-1" roles={["ADMIN"]} />);
    expect((await screen.findByTestId("order-state")).textContent).toBe("DRAFT");
    expect(screen.getAllByTestId("order-history-entry")).toHaveLength(1);
    expect(screen.getByTestId("order-total").textContent).toContain("7.990.000");

    fireEvent.change(screen.getByLabelText("Motivo"), { target: { value: "Credito OK" } });
    fireEvent.click(screen.getByRole("button", { name: "Confirmar orden" }));

    await waitFor(() => expect(screen.getByTestId("order-state").textContent).toBe("CONFIRMED"));
    expect(screen.getByTestId("order-credit").textContent).toBe("APPROVED");
    expect(screen.getAllByTestId("order-history-entry")).toHaveLength(3);
    expect(screen.getByTestId("order-history").textContent).toContain("PENDING_VALIDATION → CONFIRMED");
    expect(screen.queryByRole("button", { name: "Confirmar orden" })).toBeNull();
    expect(screen.getByRole("button", { name: "Cancelar orden" })).toBeTruthy();

    const call = fetchMock.mock.calls.find((item) => String(item[0]).endsWith("/orders/o-1/confirm"));
    expect(String(call?.[0])).toBe("/api/bff/orders/o-1/confirm");
    expect(new Headers(call?.[1]?.headers).get("content-type")).toBe("application/json");
    expect(String(call?.[1]?.body)).toContain("Credito OK");
  });

  it("RESELLER ve la orden pero no las acciones de confirmar ni cancelar, y se le explica por que", async () => {
    fetchMock.mockResolvedValue(jsonResponse(order("DRAFT")));

    render(<OrderDetail locale="es" orderId="o-1" roles={["RESELLER"]} />);
    await screen.findByTestId("order-state");

    expect(screen.queryByRole("button", { name: "Confirmar orden" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Cancelar orden" })).toBeNull();
    expect(screen.getByText("No hay acciones disponibles para tu rol en el estado actual.")).toBeTruthy();
  });

  it("un 409 ILLEGAL_STATE_TRANSITION abre el dialogo de conflicto y recargar trae el estado real", async () => {
    let current = order("CONFIRMED", "APPROVED");
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url.endsWith("/orders/o-1/cancel")) {
        return Promise.resolve(
          jsonResponse(
            { title: "Illegal transition", status: 409, code: "ILLEGAL_STATE_TRANSITION", correlationId: "corr-9" },
            409
          )
        );
      }
      return Promise.resolve(jsonResponse(current));
    });

    render(<OrderDetail locale="es" orderId="o-1" roles={["ADMIN"]} />);
    expect((await screen.findByTestId("order-state")).textContent).toBe("CONFIRMED");

    fireEvent.click(screen.getByRole("button", { name: "Cancelar orden" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("ILLEGAL_STATE_TRANSITION")).toBeTruthy();
    expect(within(dialog).getByText("corr-9")).toBeTruthy();
    expect(within(dialog).getByText("El recurso ya no está en un estado que permita esa acción.")).toBeTruthy();
    // El estado en pantalla no cambio: sigue CONFIRMED hasta recargar.
    expect(screen.getByTestId("order-state").textContent).toBe("CONFIRMED");

    current = order("CANCELLED", "RELEASED");
    fireEvent.click(within(dialog).getByRole("button", { name: "Recargar" }));

    await waitFor(() => expect(screen.getByTestId("order-state").textContent).toBe("CANCELLED"));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.getByTestId("order-credit").textContent).toBe("RELEASED");
  });
});

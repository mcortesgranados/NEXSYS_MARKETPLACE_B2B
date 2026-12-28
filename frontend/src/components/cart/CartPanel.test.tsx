// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CartPanel } from "@/components/cart/CartPanel";

const pushMock = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push: pushMock }) }));

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

const CART = {
  id: "c-1",
  partnerId: "p-1",
  currency: "COP",
  status: "ACTIVE",
  expiresAt: "2026-12-30T10:00:00Z",
  lines: []
};

const LINE = {
  id: "l-1",
  skuId: "s-1",
  quantity: 2,
  termMonths: null,
  priceCalculationId: "calc-1",
  unitPrice: "1000.0000",
  finalPrice: "2000.0000",
  priceValidUntil: "2026-12-29T10:00:00Z",
  status: "OK",
  repriced: false
};

describe("carrito del portal (FE-03)", () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    pushMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("crea carrito, agrega linea, recalcula y navega a la cotizacion", async () => {
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      const method = init?.method ?? "GET";
      if (url.includes("/carts/c-1/lines") && method === "POST") {
        return Promise.resolve(jsonResponse({ ...CART, lines: [LINE] }));
      }
      if (url.includes("/carts/c-1/recalculate")) {
        return Promise.resolve(jsonResponse({ ...CART, lines: [{ ...LINE, repriced: true }] }));
      }
      if (url.endsWith("/quotes")) {
        return Promise.resolve(jsonResponse({ id: "q-1", status: "DRAFT", versionNumber: 1 }));
      }
      if (url.endsWith("/carts")) {
        return Promise.resolve(jsonResponse(CART));
      }
      return Promise.resolve(jsonResponse({}, 404));
    });

    render(<CartPanel locale="es" />);
    fireEvent.change(screen.getByLabelText("Partner (UUID)"), { target: { value: "p-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Crear carrito" }));
    await waitFor(() => expect(screen.getByTestId("cart-status").textContent).toBe("ACTIVE"));

    fireEvent.change(screen.getByLabelText("SKU (UUID)"), { target: { value: "s-1" } });
    fireEvent.change(screen.getByLabelText("Cantidad"), { target: { value: "2" } });
    fireEvent.click(screen.getByRole("button", { name: "Agregar" }));
    await waitFor(() => expect(screen.getByTestId("line-total").getAttribute("value")).toBe("2000.0000"));
    expect(screen.getByTestId("line-status").textContent).toBe("Vigente");

    const addCall = fetchMock.mock.calls.find((call) => String(call[0]).includes("/lines"));
    expect(String(addCall?.[0])).toContain("/api/bff/carts/c-1/lines");
    expect(JSON.parse(String(addCall?.[1]?.body))).toEqual({ skuId: "s-1", quantity: 2 });

    fireEvent.click(screen.getByRole("button", { name: "Recalcular precios" }));
    await screen.findByText("Hay líneas con precio renovado tras el recálculo.");

    fireEvent.click(screen.getByRole("button", { name: "Crear cotización" }));
    await waitFor(() => expect(pushMock).toHaveBeenCalledWith("/quotes/q-1"));
  });

  it("muestra PRICE_EXPIRED del API cuando la linea no tiene precio vigente", async () => {
    fetchMock.mockImplementation((url: string) => {
      if (String(url).endsWith("/carts")) {
        return Promise.resolve(jsonResponse(CART));
      }
      return Promise.resolve(
        jsonResponse({ title: "Price expired", status: 409, code: "PRICE_EXPIRED", correlationId: "corr-9" }, 409)
      );
    });

    render(<CartPanel locale="es" />);
    fireEvent.change(screen.getByLabelText("Partner (UUID)"), { target: { value: "p-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Crear carrito" }));
    await waitFor(() => expect(screen.getByTestId("cart-status")).toBeTruthy());

    fireEvent.change(screen.getByLabelText("SKU (UUID)"), { target: { value: "s-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Agregar" }));
    const alert = await screen.findByRole("alert");
    expect(alert.getAttribute("data-problem-code")).toBe("PRICE_EXPIRED");
    expect(screen.getByTestId("correlation-id").textContent).toBe("corr-9");
  });
});

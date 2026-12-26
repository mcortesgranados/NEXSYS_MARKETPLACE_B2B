// @vitest-environment jsdom
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { ProblemAlert } from "@/components/ProblemAlert";

describe("ProblemAlert", () => {
  it("traduce por code y muestra code y correlationId", () => {
    render(
      <ProblemAlert
        locale="es"
        problem={{ title: "Accion no autorizada", status: 403, code: "NOT_AUTHORIZED", correlationId: "corr-9" }}
      />
    );

    const alert = screen.getByRole("alert");
    expect(alert).toHaveAttribute("data-problem-code", "NOT_AUTHORIZED");
    expect(screen.getByText(/pol[ií]tica de la organizaci[oó]n deniega/iu)).toBeInTheDocument();
    expect(screen.getByTestId("correlation-id")).toHaveTextContent("corr-9");
  });

  it("en ingles usa el diccionario en y respeta retryAfter", () => {
    render(
      <ProblemAlert
        locale="en"
        problem={{ title: "Too many requests", status: 429, code: "TOO_MANY_REQUESTS", retryAfter: 4 }}
      />
    );

    expect(screen.getByText(/wait 4 s/u)).toBeInTheDocument();
    expect(screen.queryByTestId("correlation-id")).toBeNull();
  });

  it("un code desconocido cae al mensaje generico sin perder el codigo", () => {
    render(<ProblemAlert locale="es" problem={{ title: "?", status: 500, code: "RARO_NUEVO" }} />);

    expect(screen.getByText(/error inesperado/iu)).toBeInTheDocument();
    expect(screen.getByText("RARO_NUEVO")).toBeInTheDocument();
  });
});

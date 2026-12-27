import { describe, expect, it } from "vitest";
import { amountFractionDigits, formatMoney, formatPercentLabel, formatValidUntil } from "@/lib/catalog/format";

describe("formato de importes y vigencia del catalogo (FE-02)", () => {
  it("formatea una cadena decimal del API con la moneda del contrato y el idioma de la interfaz", () => {
    expect(formatMoney("2565.00", "USD", "en")).toBe("$2,565.00");
    expect(formatMoney("2565.00", "COP", "es")).toMatch(/2\.565,00/u);
    expect(formatMoney("0.0000", "COP", "es")).toMatch(/0,00/u);
    expect(formatMoney("1000", "JPY", "en")).toBe("¥1,000");
  });

  it("no inventa importes: vacio o no numerico se devuelve tal cual", () => {
    expect(formatMoney(null, "COP", "es")).toBe("");
    expect(formatMoney(undefined, "COP", "es")).toBe("");
    expect(formatMoney("no-es-numero", "COP", "es")).toBe("no-es-numero");
    expect(formatMoney("10.00", "1", "es")).toBe("1 10.00");
  });

  it("los decimales a mostrar salen del importe que envia el API", () => {
    expect(amountFractionDigits("2800.00")).toBe(2);
    expect(amountFractionDigits("1000.0000")).toBe(2);
    expect(amountFractionDigits("1000")).toBe(0);
    expect(amountFractionDigits("10.005")).toBe(3);
    expect(amountFractionDigits("0.1250")).toBe(3);
  });

  it("la vigencia se muestra en UTC de forma determinista", () => {
    expect(formatValidUntil("2026-12-27T03:00:00Z", "es")).toContain("2026");
    expect(formatValidUntil("2026-12-27T03:00:00Z", "en")).toContain("UTC");
    expect(formatValidUntil("no-es-fecha", "es")).toBe("no-es-fecha");
    expect(formatValidUntil(null, "es")).toBe("");
  });

  it("etiqueta de porcentaje y valores nulos", () => {
    expect(formatPercentLabel("20.0000")).toBe("20.0000 %");
    expect(formatPercentLabel(null)).toBe("");
  });
});

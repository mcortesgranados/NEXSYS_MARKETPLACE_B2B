import { describe, expect, it } from "vitest";
import { problemKey, resolveLocale, t, normalizeLocale } from "@/lib/i18n";
import { ProblemError, parseProblem } from "@/lib/problem";

describe("ProblemDetail del backend (RFC 9457)", () => {
  it("conserva code, correlationId, retryAfter y errors", () => {
    const problem = parseProblem(403, {
      type: "about:blank/not_authorized",
      title: "Accion no autorizada",
      status: 403,
      detail: "La politica de acceso deniega order:confirm (NO_POLICY)",
      code: "NOT_AUTHORIZED",
      correlationId: "corr-wf13-1234",
      retryAfter: 2,
      errors: [{ field: "quantity", message: "debe ser mayor que 0" }]
    });

    expect(problem.code).toBe("NOT_AUTHORIZED");
    expect(problem.correlationId).toBe("corr-wf13-1234");
    expect(problem.retryAfter).toBe(2);
    expect(problem.errors).toEqual([{ field: "quantity", message: "debe ser mayor que 0" }]);
  });

  it("tolera cuerpos vacios o ajenos y cae a INTERNAL_ERROR", () => {
    expect(parseProblem(500, undefined).code).toBe("INTERNAL_ERROR");
    expect(parseProblem(502, "texto plano").code).toBe("INTERNAL_ERROR");
    expect(parseProblem(401, { code: "" }).code).toBe("INTERNAL_ERROR");
    expect(parseProblem(401, { code: "UNAUTHENTICATED" }).title).toBe("HTTP 401");
  });

  it("ProblemError expone code, correlationId y completa retryAfter con la cabecera", () => {
    const error = new ProblemError({ title: "Demasiadas solicitudes", status: 429, code: "TOO_MANY_REQUESTS" }, 429, 3);
    expect(error).toBeInstanceOf(Error);
    expect(error.code).toBe("TOO_MANY_REQUESTS");
    expect(error.correlationId).toBeUndefined();
    expect(error.problem.retryAfter).toBe(3);
  });
});

describe("traduccion de errores por code (nunca por detail)", () => {
  it("mapea codes conocidos a su clave i18n", () => {
    expect(problemKey("NOT_AUTHORIZED")).toBe("problem.NOT_AUTHORIZED");
    expect(problemKey("TOO_MANY_REQUESTS")).toBe("problem.TOO_MANY_REQUESTS");
    expect(problemKey("CODIGO_QUE_NO_EXISTE")).toBe("problem.DEFAULT");
    expect(problemKey(undefined)).toBe("problem.DEFAULT");
  });

  it("traduce el mensaje en es y en, con retryAfter interpolado", () => {
    expect(t("es", problemKey("TOO_MANY_REQUESTS"), { retryAfter: 2 })).toContain("2 s");
    expect(t("en", problemKey("TOO_MANY_REQUESTS"), { retryAfter: 2 })).toContain("2 s");
    expect(t("en", problemKey("NOT_AUTHORIZED"))).toContain("policy");
    expect(t("es", problemKey("NOT_AUTHORIZED"))).toContain("política");
  });

  it("resuelve el idioma por Accept-Language y normaliza etiquetas", () => {
    expect(resolveLocale("en-US,en;q=0.9,es;q=0.8")).toBe("en");
    expect(resolveLocale("es-CO,es;q=0.9,en;q=0.8")).toBe("es");
    expect(resolveLocale("fr-FR,fr;q=0.9")).toBe("es");
    expect(resolveLocale(undefined)).toBe("es");
    expect(normalizeLocale("EN")).toBe("en");
    expect(normalizeLocale("de")).toBeNull();
  });

  it("interpola variables y deja intactas las que faltan", () => {
    expect(t("es", "home.title", { name: "Manuela" })).toBe("Hola, Manuela");
    expect(t("en", "home.title", { name: "Manuela" })).toBe("Hello, Manuela");
    expect(t("en", "home.title")).toBe("Hello, {name}");
  });
});

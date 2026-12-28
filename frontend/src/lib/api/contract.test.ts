import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";

import { PORTAL_ENDPOINTS, type HttpMethod } from "./contract";

/**
 * Contract tests del portal contra `docs/api/openapi.json` (FE-07). Verifican que cada operacion
 * que el portal llama existe en el contrato con su metodo, que tiene `operationId` y que los tipos
 * generados (`schema.d.ts`) incluyen la misma ruta: si el contrato cambia sin regenerar, falla aqui
 * ademas de `npm run api:check`.
 */

type OpenApiOperation = {
  operationId?: string;
};

type OpenApiDocument = {
  paths: Record<string, Partial<Record<Lowercase<HttpMethod>, OpenApiOperation>>>;
};

const OPENAPI = JSON.parse(
  readFileSync(fileURLToPath(new URL("../../../../docs/api/openapi.json", import.meta.url)), "utf8")
) as OpenApiDocument;
const SCHEMA_DTS = readFileSync(fileURLToPath(new URL("./schema.d.ts", import.meta.url)), "utf8");

/** Normaliza los parametros de ruta (`{id}`, `{quoteId}`...) para comparar plantillas. */
function normalize(path: string): string {
  return path.replace(/\{[^}]*\}/gu, "{}");
}

function operations(): Map<string, OpenApiOperation> {
  const byKey = new Map<string, OpenApiOperation>();
  for (const [path, methods] of Object.entries(OPENAPI.paths)) {
    for (const [method, operation] of Object.entries(methods)) {
      byKey.set(`${method.toUpperCase()} ${normalize(path)}`, operation ?? {});
    }
  }
  return byKey;
}

describe("contrato portal × OpenAPI", () => {
  const available = operations();

  it("cada operacion que usa el portal existe en el OpenAPI con su metodo", () => {
    const missing = PORTAL_ENDPOINTS.filter(
      (endpoint) => !available.has(`${endpoint.method} ${normalize(endpoint.path)}`)
    ).map((endpoint) => `${endpoint.method} ${endpoint.path} (${endpoint.usedBy})`);

    expect(missing).toEqual([]);
  });

  it("cada operacion del portal publica un operationId en el contrato", () => {
    const withoutOperationId = PORTAL_ENDPOINTS.filter((endpoint) => {
      const operation = available.get(`${endpoint.method} ${normalize(endpoint.path)}`);
      return !operation?.operationId;
    }).map((endpoint) => `${endpoint.method} ${endpoint.path}`);

    expect(withoutOperationId).toEqual([]);
  });

  it("los tipos generados incluyen todas las rutas del portal", () => {
    const missingInTypes = PORTAL_ENDPOINTS.filter((endpoint) => !SCHEMA_DTS.includes(`"${endpoint.path}":`)).map(
      (endpoint) => endpoint.path
    );

    expect(missingInTypes).toEqual([]);
  });

  it("la lista de endpoints no tiene duplicados", () => {
    const keys = PORTAL_ENDPOINTS.map((endpoint) => `${endpoint.method} ${normalize(endpoint.path)}`);
    expect(new Set(keys).size).toBe(keys.length);
  });
});

import { defineConfig, globalIgnores } from "eslint/config";
import nextVitals from "eslint-config-next/core-web-vitals";
import nextTs from "eslint-config-next/typescript";

export default defineConfig([
  ...nextVitals,
  ...nextTs,
  {
    rules: {
      // FE-01: los tokens nunca viajan al cliente; el uso de localStorage está prohibido por regla.
      "no-restricted-globals": ["error", { name: "localStorage", message: "Los tokens viven en una cookie httpOnly; prohibido localStorage (11 §3)." }]
    }
  },
  globalIgnores([".next/**", "out/**", "build/**", "next-env.d.ts", "src/lib/api/schema.d.ts"])
]);

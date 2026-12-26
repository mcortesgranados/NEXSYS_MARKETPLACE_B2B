import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

export default defineConfig({
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url))
    }
  },
  // Next reescribe tsconfig.json con "jsx": "react-jsx"; se fija tambien aqui para que Vitest
  // (Vite 8 / oxc) transforme el JSX con el runtime automatico de React aunque el tsconfig cambie.
  oxc: {
    jsx: { runtime: "automatic" }
  } as never,
  test: {
    globals: true,
    environment: "node",
    include: ["src/**/*.test.{ts,tsx}"],
    setupFiles: ["./vitest.setup.ts"]
  }
});

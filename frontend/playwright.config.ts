import { defineConfig, devices } from "@playwright/test";

/**
 * E2E del portal (FE-07). Levanta dos servidores:
 *  - el backend simulado `e2e/stub-backend.mjs` (contrato `/api/v1`, ProblemDetail, maquina de estados);
 *  - el portal en `next start` (build previo: `npm run build`) con `NEXSYS_AUTH_MODE=local` apuntando al stub.
 * En CI el job `e2e` construye, instala Chromium y ejecuta `npx playwright test`.
 */

const PORTAL = "http://127.0.0.1:3100";
const STUB = "http://127.0.0.1:4010";

export default defineConfig({
  testDir: "./e2e",
  testMatch: /.*\.spec\.ts$/u,
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 60_000,
  expect: {
    timeout: 10_000
  },
  reporter: [["list"]],
  use: {
    baseURL: PORTAL,
    locale: "es-CO",
    timezoneId: "America/Bogota",
    trace: "retain-on-failure"
  },
  projects: [
    {
      name: "chromium",
      use: { ...devices["Desktop Chrome"] }
    }
  ],
  webServer: [
    {
      command: "node e2e/stub-backend.mjs",
      url: `${STUB}/health`,
      reuseExistingServer: !process.env.CI,
      timeout: 30_000
    },
    {
      command: "npx next start -p 3100",
      url: `${PORTAL}/login`,
      reuseExistingServer: false,
      timeout: 90_000,
      env: {
        NEXSYS_AUTH_MODE: "local",
        NEXSYS_API_BASE_URL: STUB,
        NEXSYS_PORTAL_URL: PORTAL,
        NEXSYS_DEMO_TENANT_ID: "11111111-1111-4111-8111-111111111111",
        NEXSYS_DEMO_SUBJECT: "manuela",
        NEXSYS_DEMO_ROLES: "ADMIN"
      }
    }
  ]
});

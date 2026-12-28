import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

import { PARTNER_ID, SKU_ID, login } from "./support";

/**
 * Accesibilidad AA con axe (FE-07, 11 §7): rutas clave del portal sin violaciones serias ni
 * criticas segun WCAG 2.0/2.1 A y AA. El backend simulado responde lo minimo para que cada pantalla
 * renderice su estado inicial (incluidos los estados vacios de listados).
 */

const AUTH_ROUTES = [
  "/",
  `/catalog?partnerId=${PARTNER_ID}`,
  `/catalog/${SKU_ID}?partnerId=${PARTNER_ID}`,
  `/cart?partnerId=${PARTNER_ID}`,
  "/quotes",
  "/orders",
  "/invoices"
];

async function seriousViolations(page: Page): Promise<string[]> {
  const result = await new AxeBuilder({ page })
    .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"])
    .analyze();
  return result.violations
    .filter((violation) => violation.impact === "serious" || violation.impact === "critical")
    .map((violation) => {
      const targets = violation.nodes
        .slice(0, 3)
        .map((node) => node.target.join(" "))
        .join(" | ");
      return `${violation.id} (${violation.impact}): ${targets}`;
    });
}

test("axe: /login sin sesion no tiene violaciones serias ni criticas", async ({ page }) => {
  await page.goto("/login");
  await page.waitForLoadState("networkidle");

  expect(await seriousViolations(page)).toEqual([]);
});

test("axe: rutas clave con sesion no tienen violaciones serias ni criticas", async ({ page }) => {
  const findings: string[] = [];

  await login(page, "manuela", "ADMIN");
  for (const route of AUTH_ROUTES) {
    await page.goto(route);
    await page.waitForLoadState("networkidle");
    for (const finding of await seriousViolations(page)) {
      findings.push(`${route} ${finding}`);
    }
  }

  expect(findings).toEqual([]);
});

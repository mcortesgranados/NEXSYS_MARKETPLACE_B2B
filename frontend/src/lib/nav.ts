/**
 * Navegacion por rol del portal (11 §2 y §4, FE-01). La UI oculta lo que el rol no puede usar, pero
 * la autorizacion real la impone el backend: si un endpoint responde 403, se muestra su code y su
 * correlationId. Un permiso explicito de `/me` (tabla role_permission) tambien habilita la seccion.
 */

import type { I18nKey } from "@/lib/i18n";

export type PortalSection = "catalog" | "quotes" | "orders" | "invoices" | "admin";

export type NavItem = {
  section: PortalSection;
  href: string;
  labelKey: I18nKey;
  descriptionKey: I18nKey;
  permission: string;
};

export const NAV_ITEMS: readonly NavItem[] = [
  {
    section: "catalog",
    href: "/catalog",
    labelKey: "nav.catalog",
    descriptionKey: "home.sectionCatalog",
    permission: "catalog:read"
  },
  {
    section: "quotes",
    href: "/quotes",
    labelKey: "nav.quotes",
    descriptionKey: "home.sectionQuotes",
    permission: "quote:read"
  },
  {
    section: "orders",
    href: "/orders",
    labelKey: "nav.orders",
    descriptionKey: "home.sectionOrders",
    permission: "order:read"
  },
  {
    section: "invoices",
    href: "/invoices",
    labelKey: "nav.invoices",
    descriptionKey: "home.sectionInvoices",
    permission: "invoice:read"
  },
  {
    section: "admin",
    href: "/admin",
    labelKey: "nav.admin",
    descriptionKey: "home.sectionAdmin",
    permission: "access-policy:read"
  }
];

const ALL: readonly PortalSection[] = ["catalog", "quotes", "orders", "invoices", "admin"];

/** Secciones visibles por rol de fabrica (matriz de 11 §2 y de PermissionCatalog del backend). */
export const ROLE_SECTIONS: Readonly<Record<string, readonly PortalSection[]>> = {
  ADMIN: ALL,
  SALES_MANAGER: ["catalog", "quotes", "orders", "invoices"],
  SALES: ["catalog", "quotes", "orders", "invoices"],
  RESELLER: ["catalog", "quotes", "orders", "invoices"],
  FINANCE: ["catalog", "orders", "invoices"],
  VIEWER: ["catalog", "quotes", "invoices"],
  PLATFORM_ADMIN: ["catalog"]
};

export type IdentityLike = {
  roles?: readonly string[] | null;
  permissions?: readonly string[] | null;
};

export function sectionsForRoles(roles: readonly string[] | null | undefined): Set<PortalSection> {
  const sections = new Set<PortalSection>();
  for (const role of roles ?? []) {
    const allowed = ROLE_SECTIONS[role.trim().toUpperCase()];
    for (const section of allowed ?? []) {
      sections.add(section);
    }
  }
  return sections;
}

export function visibleNav(identity: IdentityLike): NavItem[] {
  const byRole = sectionsForRoles(identity.roles);
  const permissions = new Set((identity.permissions ?? []).map((permission) => permission.trim().toLowerCase()));
  return NAV_ITEMS.filter(
    (item) => byRole.has(item.section) || permissions.has(item.permission.toLowerCase())
  );
}

export function canSee(identity: IdentityLike, section: PortalSection): boolean {
  return visibleNav(identity).some((item) => item.section === section);
}

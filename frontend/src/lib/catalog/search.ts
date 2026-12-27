/**
 * Parametros de la busqueda del catalogo (FE-02, WF-11): la URL es la fuente de verdad de la busqueda
 * (`q`, `attrs`, `page`, `skuId`). `attrs` viaja como `codigo=valor` separados por coma, igual que el
 * contrato de `GET /api/v1/catalog/search`.
 */

export type CatalogSearchState = {
  partnerId: string;
  q: string;
  attrs: readonly string[];
  page: number;
  size?: number;
};

export const DEFAULT_PAGE_SIZE = 20;

/** `codigo=valor` de un facet (codigo de atributo y valor normalizado tal como los devuelve el API). */
export function attrPair(code: string, value: string): string {
  return `${code}=${value}`;
}

/** Agrega o quita un `codigo=valor` de la lista de filtros activos (sin duplicados). */
export function toggleAttr(attrs: readonly string[], pair: string): string[] {
  return attrs.includes(pair) ? attrs.filter((item) => item !== pair) : [...attrs, pair];
}

/** Construye la query string de `GET /api/v1/catalog/search` (sin el signo de interrogacion). */
export function buildSearchQuery(state: CatalogSearchState): string {
  const params = new URLSearchParams();
  params.set("partnerId", state.partnerId);
  if (state.q.trim().length > 0) {
    params.set("q", state.q.trim());
  }
  if (state.attrs.length > 0) {
    params.set("attrs", state.attrs.join(","));
  }
  params.set("page", String(Math.max(0, state.page)));
  params.set("size", String(state.size ?? DEFAULT_PAGE_SIZE));
  return params.toString();
}

/** Query string de la ficha de SKU: la misma busqueda con `skuId` (FE-02, extension de WF-11). */
export function buildSkuQuery(partnerId: string, skuId: string): string {
  const params = new URLSearchParams();
  params.set("partnerId", partnerId);
  params.set("skuId", skuId);
  params.set("page", "0");
  params.set("size", "1");
  return params.toString();
}

/** Enlace a la ficha de SKU conservando el partner. */
export function skuHref(partnerId: string, skuId: string): string {
  return `/catalog/${encodeURIComponent(skuId)}?partnerId=${encodeURIComponent(partnerId)}`;
}

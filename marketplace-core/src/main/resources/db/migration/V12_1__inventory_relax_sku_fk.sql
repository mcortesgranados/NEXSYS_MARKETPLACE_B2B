-- V12_1: stock_item no exige fila en sku (el SKU es de otro contexto, catalog). Las pruebas de orden de
-- E8/WF-26 usan SKUs sinteticos sin producto; la coherencia SKU<->tenant la valida el caso de uso de
-- recepcion cuando el SKU viene del catalogo (se declara como limite en docs/06). Se conserva la FK a
-- inventory_node y el CHECK de no sobreventa, que es la invariante de negocio.
ALTER TABLE stock_item DROP CONSTRAINT fk_stock_item_sku;

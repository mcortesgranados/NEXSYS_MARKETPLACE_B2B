package com.nexsys.marketplace.catalog.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** WF-11: normalizacion del texto de busqueda y su mantenimiento en {@link Product}. */
class SearchTextTest {

    @Test
    void normaliza_acentos_mayusculas_y_signos() {
        assertEquals("portatil nexsys 14 16gb", SearchText.normalize("Portátil  Nexsys 14\" 16GB"));
        assertEquals("servidor 2u", SearchText.normalize("  Servidor  2U  "));
        assertEquals("", SearchText.normalize(null));
        assertEquals("", SearchText.normalize("  "));
        assertEquals("", SearchText.normalize("¡!¿?"));
    }

    @Test
    void tokens_parte_la_consulta_en_palabras_normalizadas() {
        assertEquals(List.of("portatil", "16", "gb", "512", "gb"), SearchText.tokens("Portátil 16 GB 512 GB"));
        assertEquals(List.of(), SearchText.tokens(" "));
        assertEquals(List.of(), SearchText.tokens(null));
    }

    @Test
    void compose_recorta_a_mil_caracteres() {
        String largo = "a".repeat(1500);

        String text = SearchText.compose("Laptop", List.of(largo));

        assertEquals(SearchText.MAX_LENGTH, text.length());
        assertTrue(text.startsWith("laptop"));
    }

    @Test
    void producto_recalcula_search_text_al_agregar_y_archivar_sku() {
        Product product = Product.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null,
                ProductType.HARDWARE, "Portátil Nexsys 14", "Equipo corporativo");
        assertEquals("portatil nexsys 14", product.getSearchText());

        Sku sku = Sku.create("nex-lap14-16", "Laptop 16GB 512GB", null, null, null, null,
                "{\"ram_gb\":16,\"storage_gb\":512}");
        product.addSku(sku);
        assertTrue(product.getSearchText().contains("laptop 16gb 512gb"));
        assertTrue(product.getSearchText().contains("ram gb 16"));
        assertTrue(product.getSearchText().contains("storage gb 512"));

        product.archiveSku(sku.getId());
        assertFalse(product.getSearchText().contains("512gb"), "el SKU archivado sale del texto de busqueda");
        assertEquals("portatil nexsys 14", product.getSearchText());
    }
}

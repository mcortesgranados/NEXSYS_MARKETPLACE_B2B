package com.nexsys.marketplace.shared.domain;

import java.util.List;

/**
 * Pagina de resultados independiente del framework: los puertos de dominio no conocen Spring Data.
 */
public record PageResult<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public PageResult {
        content = List.copyOf(content);
    }
}

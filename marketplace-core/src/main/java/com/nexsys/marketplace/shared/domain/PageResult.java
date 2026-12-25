package com.nexsys.marketplace.shared.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Pagina de resultados independiente del framework: los puertos de dominio no conocen Spring Data.
 */
public record PageResult<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public PageResult {
        content = List.copyOf(content);
    }

    /** Misma pagina con el contenido transformado (WF-14: de entidad a DTO de aplicacion). */
    public <R> PageResult<R> map(Function<? super T, ? extends R> mapper) {
        List<R> mapped = new ArrayList<>(content.size());
        for (T item : content) {
            mapped.add(mapper.apply(item));
        }
        return new PageResult<>(mapped, page, size, totalElements, totalPages);
    }
}

package com.nexsys.marketplace.shared.api;

import com.nexsys.marketplace.shared.domain.PageResult;

import java.util.List;
import java.util.function.Function;

/**
 * Representacion uniforme de una pagina en la API. Todas las listas grandes se devuelven asi.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last
) {

    public static <S, T> PageResponse<T> from(PageResult<S> result, Function<S, T> mapper) {
        return new PageResponse<>(
                result.content().stream().map(mapper).toList(),
                result.page(),
                result.size(),
                result.totalElements(),
                result.totalPages(),
                result.page() <= 0,
                result.page() >= result.totalPages() - 1
        );
    }
}

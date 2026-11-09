package ru.storeops.core.contracting.application;

import java.util.function.Function;
import ru.storeops.core.contracting.domain.PageSlice;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;

/** Перевод доменного слайса в API-конверт страницы. */
public final class PageResponses {

    private PageResponses() {
    }

    public static <S, V> PageResponse<V> from(PageSlice<S> slice, PageRequest request, Function<S, V> mapper) {
        int totalPages = request.size() <= 0 ? 0 : (int) Math.ceil((double) slice.total() / request.size());
        return new PageResponse<>(slice.content().stream().map(mapper).toList(),
                request.page(), request.size(), slice.total(), totalPages);
    }
}

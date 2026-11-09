package ru.storeops.core.shared.application;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * API-level pagination parameters. Clamped: page >= 0, 1 <= size <= 100.
 */
public record PageRequest(int page, int size, List<SortOrder> sort) {

    private static final int MAX_PAGE_SIZE = 100;

    public PageRequest {
        page = Math.max(page, 0);
        size = size <= 0 ? 20 : Math.min(size, MAX_PAGE_SIZE);
        sort = sort == null ? List.of() : List.copyOf(sort);
    }

    public static PageRequest of(int page, int size) {
        return new PageRequest(page, size, List.of());
    }

    public static PageRequest of(int page, int size, SortOrder... sort) {
        return new PageRequest(page, size, List.of(sort));
    }

    public Pageable toPageable() {
        Sort springSort = Sort.unsorted();
        if (!sort.isEmpty()) {
            springSort = Sort.by(sort.stream()
                    .map(order -> new Sort.Order(order.direction(), order.field()))
                    .toList());
        }
        return org.springframework.data.domain.PageRequest.of(page, size, springSort);
    }
}

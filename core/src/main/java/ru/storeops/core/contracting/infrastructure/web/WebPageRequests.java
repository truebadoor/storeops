package ru.storeops.core.contracting.infrastructure.web;

import java.util.List;
import org.springframework.data.domain.Sort;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.SortOrder;

/** Разбор параметров пагинации ?page=&size=&sort=field:asc|desc. */
final class WebPageRequests {

    private WebPageRequests() {
    }

    static PageRequest parse(Integer page, Integer size, List<String> sort) {
        List<SortOrder> orders = sort == null ? List.of() : sort.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> {
                    String[] parts = value.split(":");
                    Sort.Direction direction = parts.length > 1 && "desc".equalsIgnoreCase(parts[1])
                            ? Sort.Direction.DESC
                            : Sort.Direction.ASC;
                    return new SortOrder(parts[0], direction);
                })
                .toList();
        return new PageRequest(page == null ? 0 : page, size == null ? 20 : size, orders);
    }
}

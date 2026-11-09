package ru.storeops.core.directory.infrastructure.persistence;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Утилиты перевода API-пагинации в Spring Data Pageable с детерминированным
 * дефолтом сортировки (createdAt asc, id asc).
 */
final class Pageables {

    private Pageables() {
    }

    static Pageable of(ru.storeops.core.shared.application.PageRequest request) {
        if (!request.sort().isEmpty()) {
            return request.toPageable();
        }
        Sort sort = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
        return PageRequest.of(request.page(), request.size(), sort);
    }
}

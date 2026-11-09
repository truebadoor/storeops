package ru.storeops.core.shared.application;

import org.springframework.data.domain.Sort;

/** Single sorting instruction for {@link PageRequest}. */
public record SortOrder(String field, Sort.Direction direction) {

    public static SortOrder desc(String field) {
        return new SortOrder(field, Sort.Direction.DESC);
    }

    public static SortOrder asc(String field) {
        return new SortOrder(field, Sort.Direction.ASC);
    }
}

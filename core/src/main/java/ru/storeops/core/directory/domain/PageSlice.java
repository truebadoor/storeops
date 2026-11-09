package ru.storeops.core.directory.domain;

import java.util.List;

/**
 * Независимая от Spring страница результатов запроса к репозиторию
 * (порт домена остаётся чистым POJO-контрактом).
 *
 * @param content элементы текущей страницы
 * @param total   общее количество элементов по фильтру
 */
public record PageSlice<T>(List<T> content, long total) {

    public static <T> PageSlice<T> of(List<T> content, long total) {
        return new PageSlice<>(List.copyOf(content), total);
    }
}

package ru.storeops.core.directory.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория торговых сетей. */
public interface NetworkRepository {

    Network save(Network network);

    Optional<Network> findById(UUID id);

    /** Занят ли код сети (с исключением проверяемой записи при обновлении). */
    boolean existsByCode(String code, UUID excludeId);

    /**
     * Поиск сетей по фильтрам {@code criteria} (статус, скоуп пользователя, {@code q}
     * по code/name).
     */
    PageSlice<Network> search(NetworkCriteria criteria, PageRequest pageRequest);
}
